"""LoRA SFT / conditional reward training. Run from any directory with --config."""
from common import *
import argparse, os, torch, time
from contextlib import nullcontext
from torch.utils.data import Dataset
from transformers import (AutoModelForCausalLM, AutoModelForSequenceClassification, AutoTokenizer,
    Trainer, TrainerCallback, TrainingArguments, Qwen3Config, Qwen3ForCausalLM, Qwen3ForSequenceClassification, set_seed)
from peft import LoraConfig, TaskType, get_peft_model, PeftModel

class Examples(Dataset):
    def __init__(self,path,tok,mode,limit=None,max_length=8192,trace_indices=False):
        self.rows=[]
        for row in read(path)[:limit]:
            if mode=='sft':
                messages=row['messages']
                ids=tok.apply_chat_template(messages,tokenize=True,enable_thinking=False,add_generation_prompt=False)
                prefix=tok.apply_chat_template(messages[:-1],tokenize=True,enable_thinking=False,add_generation_prompt=True)
                if ids[:len(prefix)]!=prefix:raise ValueError('Chat template prefix does not match.')
                if len(ids)>max_length:raise ValueError(f'Example exceeds configured {max_length} tokens.')
                self.rows.append(dict(input_ids=ids,attention_mask=[1]*len(ids),labels=[-100]*len(prefix)+ids[len(prefix):]))
            else:
                pair={}
                for side in ['chosen','rejected']:
                    ids=tok.apply_chat_template(row['prompt']+row[side],tokenize=True,enable_thinking=False,add_generation_prompt=False)
                    if len(ids)>max_length:raise ValueError(f'Reward input exceeds configured {max_length} tokens.')
                    pair[side]=dict(input_ids=ids,attention_mask=[1]*len(ids))
                self.rows.append(pair)
        if trace_indices:
            for index,row in enumerate(self.rows):row['_example_index']=index
    def __len__(self):return len(self.rows)
    def __getitem__(self,i):return self.rows[i]

class Collator:
    def __init__(self,tok,mode):self.tok=tok;self.mode=mode
    def pad(self,features,labels=False):
        n=max(len(x['input_ids']) for x in features);pad=self.tok.pad_token_id
        result={k:torch.tensor([x[k]+[pad if k=='input_ids' else -100 if k=='labels' else 0]*(n-len(x[k])) for x in features])
                for k in ['input_ids','attention_mask']+(['labels'] if labels else [])}
        return result
    def __call__(self,features):
        if self.mode=='sft':
            result=self.pad(features,True)
            if '_example_index' in features[0]:result['_example_indices']=torch.tensor([f['_example_index'] for f in features])
            return result
        # Same forward pass and padding width for chosen/rejected, followed by pairwise loss.
        packed=self.pad([f['chosen'] for f in features]+[f['rejected'] for f in features]);n=len(features)
        result={side+'_'+k:v[:n] if side=='chosen' else v[n:] for side in ['chosen','rejected'] for k,v in packed.items()}
        if '_example_index' in features[0]:result['_example_indices']=torch.tensor([f['_example_index'] for f in features])
        return result

def record_training_indices(trainer,model,inputs):
    indices=inputs.pop('_example_indices',None)
    if indices is not None and model.training:
        if not hasattr(trainer,'train_seen_indices'):trainer.train_seen_indices=set()
        trainer.train_seen_indices.update(indices.detach().cpu().tolist())

class RewardTrainer(Trainer):
    def compute_loss(self,model,inputs,return_outputs=False,num_items_in_batch=None):
        record_training_indices(self,model,inputs)
        merged={k:torch.cat([inputs['chosen_'+k],inputs['rejected_'+k]],dim=0) for k in ['input_ids','attention_mask']}
        output=model(**merged);values=output.logits.squeeze(-1);n=values.shape[0]//2
        loss=-torch.nn.functional.logsigmoid(values[:n]-values[n:]).mean()
        return (loss,dict(logits=values)) if return_outputs else loss
    def prediction_step(self,model,inputs,prediction_loss_only,ignore_keys=None):
        inputs=self._prepare_inputs(inputs)
        with torch.no_grad(),self.compute_loss_context_manager():
            loss,output=self.compute_loss(model,inputs,return_outputs=True)
        return loss.detach(),None,None

class TeachingSFTTrainer(Trainer):
    def __init__(self,*args,selected_logits=False,activation_offload=False,**kwargs):
        self.selected_logits=selected_logits;self.activation_offload=activation_offload
        super().__init__(*args,**kwargs)
    def _fsdp_qlora_plugin_updates(self):
        super()._fsdp_qlora_plugin_updates()
        if getattr(self,'_teaching_fsdp_policy',None) is not None:
            self.accelerator.state.fsdp_plugin.auto_wrap_policy=self._teaching_fsdp_policy
    def compute_loss(self,model,inputs,return_outputs=False,num_items_in_batch=None):
        record_training_indices(self,model,inputs)
        if self.selected_logits:
            if inputs['labels'].shape[0]!=1:raise ValueError('Selected-logit training requires per-device batch size 1.')
            shifted=torch.nn.functional.pad(inputs['labels'],(0,1),value=-100)[:,1:]
            positions=torch.where(shifted[0]!=-100)[0]
            if positions.numel()==0:raise ValueError('No supervised assistant tokens.')
            keep=shifted.shape[-1]-int(positions[0])
            inputs=dict(inputs,logits_to_keep=keep,shift_labels=shifted[:,-keep:])
        context=torch.autograd.graph.save_on_cpu(pin_memory=True) if self.activation_offload and model.training and inputs['input_ids'].is_cuda else nullcontext()
        with context:
            return super().compute_loss(model,inputs,return_outputs=return_outputs,num_items_in_batch=num_items_in_batch)

class RunRecords(TrainerCallback):
    def __init__(self,output,all_devices=False):self.output=output;self.all_devices=all_devices
    def on_log(self,args,state,control,logs=None,**kwargs):
        if state.is_world_process_zero and logs:
            self.output.mkdir(parents=True,exist_ok=True)
            with (self.output/'training_log.jsonl').open('a') as f:
                f.write(js(dict(step=state.global_step,**logs))+'\n')
    def on_evaluate(self,args,state,control,metrics=None,**kwargs):
        if state.is_world_process_zero and metrics:
            save(self.output/('baseline_dev_metrics.json' if state.global_step==0 else 'latest_dev_metrics.json'),
                 dict(step=state.global_step,**metrics))
    def record_memory(self,args,state,event):
        if args.use_cpu or not torch.cuda.is_available():return
        self.output.mkdir(parents=True,exist_ok=True)
        for device in range(torch.cuda.device_count()) if self.all_devices else [args.device]:
            free,total=torch.cuda.mem_get_info(device)
            rank=device if self.all_devices else args.process_index
            row=dict(step=state.global_step,event=event,time=time.time(),rank=rank,
                     allocated_gib=torch.cuda.memory_allocated(device)/2**30,
                     reserved_gib=torch.cuda.memory_reserved(device)/2**30,
                     peak_reserved_gib=torch.cuda.max_memory_reserved(device)/2**30,
                     total_gpu_used_gib=(total-free)/2**30)
            with (self.output/f'gpu_trace_rank{rank}.jsonl').open('a') as f:f.write(js(row)+'\n')
    def on_train_begin(self,args,state,control,**kwargs):
        if getattr(self,'expect_ddp',False):
            assert isinstance(self.trainer.model_wrapped,torch.nn.parallel.DistributedDataParallel),'Expected six-worker synchronized DDP training.'
            save(self.output/f'distributed_runtime.rank{args.process_index}.json',dict(rank=args.process_index,world_size=args.world_size,
                wrapped_model=type(self.trainer.model_wrapped).__name__,data_loader_workers=args.dataloader_num_workers))
        self.record_memory(args,state,'begin')
    def on_step_end(self,args,state,control,**kwargs):self.record_memory(args,state,'step')

def main():
    parser=argparse.ArgumentParser();parser.add_argument('--config',required=True);parser.add_argument('--adapter')
    parser.add_argument('--resume');parser.add_argument('--smoke',action='store_true')
    parser.add_argument('--smoke-output',default='outputs/smoke');a=parser.parse_args()
    path=Path(a.config);cfg=json.loads(path.read_text());set_seed(cfg['seed'])
    mode=cfg['mode'];cfg['model']=model_path('reward' if mode=='rm' else 'base',cfg.get('model'));cfg['world_size']=int(os.environ.get('WORLD_SIZE','1'));tok=AutoTokenizer.from_pretrained(ROOT/'configs/tokenizer',local_files_only=True)
    tok.padding_side='right';tok.pad_token=tok.eos_token if tok.pad_token_id is None else tok.pad_token
    limit=2 if a.smoke else None
    train=Examples(ROOT/cfg['train_file'],tok,mode,limit,cfg['max_length'],cfg.get('record_example_coverage',False));dev=Examples(ROOT/cfg['dev_file'],tok,mode,limit,cfg['max_length'])
    output=Path(a.smoke_output) if a.smoke else ROOT/cfg['output_dir']
    args=TrainingArguments(output_dir=str(output),num_train_epochs=cfg['epochs'],learning_rate=cfg['learning_rate'],
        per_device_train_batch_size=cfg.get('batch_size',1),per_device_eval_batch_size=cfg.get('eval_batch_size',1),
        gradient_accumulation_steps=1 if a.smoke else cfg['gradient_accumulation_steps'],
        bf16=not a.smoke,gradient_checkpointing=not a.smoke,gradient_checkpointing_kwargs={'use_reentrant':False},
        max_steps=1 if a.smoke else cfg.get('max_steps',-1),eval_strategy='no' if a.smoke else cfg.get('eval_strategy','epoch'),
        eval_steps=cfg.get('eval_steps'),eval_on_start=cfg.get('eval_on_start',False) and not a.smoke,
        save_strategy='no' if a.smoke else cfg.get('save_strategy','epoch'),save_steps=cfg.get('save_steps',500),save_total_limit=3,
        load_best_model_at_end=not a.smoke and cfg.get('load_best_model_at_end',True),metric_for_best_model='eval_loss',greater_is_better=False,
        logging_steps=1 if a.smoke else cfg.get('logging_steps',5),report_to=[],remove_unused_columns=False,
        prediction_loss_only=True,seed=cfg['seed'],data_seed=cfg['seed'],warmup_ratio=0 if a.smoke else cfg.get('warmup_ratio',.03),lr_scheduler_type='cosine',
        optim=cfg.get('optim','adamw_torch'),dataloader_num_workers=cfg.get('dataloader_num_workers',0),
        dataloader_persistent_workers=cfg.get('dataloader_num_workers',0)>0,dataloader_prefetch_factor=2 if cfg.get('dataloader_num_workers',0)>0 else None,
        label_names=['labels'] if mode=='sft' else [],
        use_cpu=a.smoke,ddp_find_unused_parameters=False)
    _ = args.device
    if not a.smoke and cfg.get('gpu_memory_fraction'):
        for device in range(torch.cuda.device_count()) if cfg.get('model_parallel') else [args.device]:
            torch.cuda.set_per_process_memory_fraction(cfg['gpu_memory_fraction'],device)
    if a.smoke:
        config=Qwen3Config(vocab_size=len(tok),hidden_size=32,intermediate_size=64,num_hidden_layers=1,
            num_attention_heads=2,num_key_value_heads=1,head_dim=16,max_position_embeddings=8192,
            pad_token_id=tok.pad_token_id,eos_token_id=tok.eos_token_id,num_labels=1)
        model=Qwen3ForCausalLM(config) if mode=='sft' else Qwen3ForSequenceClassification(config)
        # Smoke tests keep a full assistant target from a short real row where possible.
    else:
        klass=AutoModelForCausalLM if mode=='sft' else AutoModelForSequenceClassification
        kwargs=dict(revision=cfg['model_revision'],torch_dtype=torch.bfloat16,attn_implementation='sdpa',local_files_only=Path(cfg['model']).is_dir())
        if cfg.get('load_in_4bit'):
            from transformers import BitsAndBytesConfig
            kwargs['quantization_config']=BitsAndBytesConfig(load_in_4bit=True,bnb_4bit_quant_type='nf4',bnb_4bit_compute_dtype=torch.bfloat16,bnb_4bit_use_double_quant=True)
        if cfg.get('model_parallel'):
            if torch.cuda.device_count()>4:raise ValueError('Expose at most the authorized four GPUs.')
            kwargs.update(device_map='balanced',max_memory={**{i:cfg.get('max_memory_per_gpu','18GiB') for i in range(torch.cuda.device_count())},'cpu':'128GiB'})
        elif cfg.get('load_to_local_device'):
            kwargs['device_map']={'':args.device.index}
        if mode=='rm':kwargs.update(num_labels=1)
        model=klass.from_pretrained(cfg['model'],**kwargs)
        if cfg.get('load_in_4bit'):
            from peft import prepare_model_for_kbit_training
            model=prepare_model_for_kbit_training(model,use_gradient_checkpointing=True,gradient_checkpointing_kwargs={'use_reentrant':False})
            model.get_input_embeddings().to(dtype=torch.bfloat16)
            model.get_output_embeddings().to(dtype=torch.bfloat16)
    model.config.pad_token_id=tok.pad_token_id;model.config.use_cache=False
    if cfg.get('model_parallel'):
        assert all(device not in ('cpu','disk') for device in model.hf_device_map.values()),'Training parameters spilled out of the four GPUs.'
        model.is_parallelizable=True;model.model_parallel=True
    if mode=='rm' and cfg.get('initial_score_head') and not a.smoke:
        # Before LoRA wrapping: keep the exact randomly initialized head for the pre-training comparison.
        from safetensors.torch import save_file,load_file
        head_path=ROOT/cfg['initial_score_head'];head_path.parent.mkdir(parents=True,exist_ok=True)
        distributed=torch.distributed.is_available() and torch.distributed.is_initialized()
        if (not distributed or torch.distributed.get_rank()==0) and not head_path.exists():
            temporary=head_path.with_suffix('.tmp')
            save_file({k:v.detach().cpu().contiguous() for k,v in model.score.state_dict().items()},str(temporary));os.replace(temporary,head_path)
        if distributed:torch.distributed.barrier()
        model.score.load_state_dict(load_file(str(head_path)))
    adapter=a.adapter or (str(ROOT/cfg['initial_adapter']) if cfg.get('initial_adapter') and not a.smoke else None)
    if adapter:model=PeftModel.from_pretrained(model,adapter,is_trainable=True)
    else:
        lc=LoraConfig(r=cfg['lora_rank'],lora_alpha=cfg['lora_alpha'],lora_dropout=.05,
            target_modules=['q_proj','k_proj','v_proj','o_proj','gate_proj','up_proj','down_proj'],
            task_type=TaskType.CAUSAL_LM if mode=='sft' else TaskType.SEQ_CLS,
            modules_to_save=['score'] if mode=='rm' else None)
        model=get_peft_model(model,lc)
    trainable_count=sum(p.numel() for p in model.parameters() if p.requires_grad)
    if mode=='sft':
        assert all('lora_' in n for n,p in model.named_parameters() if p.requires_grad),'Unexpected trainable base weights'
    klass=TeachingSFTTrainer if mode=='sft' else RewardTrainer
    trainer_options=dict(selected_logits=cfg.get('selected_logits',False),activation_offload=cfg.get('activation_offload',False)) if mode=='sft' else {}
    recorder=RunRecords(output,all_devices=cfg.get('model_parallel',False))
    trainer=klass(model=model,args=args,train_dataset=train,eval_dataset=dev,data_collator=Collator(tok,mode),processing_class=tok,
                  callbacks=[recorder],**trainer_options)
    recorder.trainer=trainer;recorder.expect_ddp=cfg.get('load_to_local_device',False) and int(os.environ.get('WORLD_SIZE','1'))>1
    if mode=='rm':trainer.model_accepts_loss_kwargs=False
    plugin=getattr(trainer.accelerator.state,'fsdp_plugin',None)
    if plugin:
        from peft.utils.other import fsdp_auto_wrap_policy
        base_policy=fsdp_auto_wrap_policy(trainer.model)
        if cfg.get('wrap_vocabulary_layers',False):
            # Otherwise the two large vocabulary matrices share the root FSDP unit,
            # whose initial flattening needs both full matrices plus a shard on GPU.
            def shared_policy(module,recurse,nonwrapped_numel):
                vocabulary_leaf=isinstance(module,(torch.nn.Embedding,torch.nn.Linear)) and module.weight.numel()>500_000_000
                return vocabulary_leaf or base_policy(module=module,recurse=recurse,nonwrapped_numel=nonwrapped_numel)
            plugin.auto_wrap_policy=shared_policy
            trainer._teaching_fsdp_policy=shared_policy
        else:plugin.auto_wrap_policy=base_policy
    result=trainer.train(resume_from_checkpoint=a.resume)
    if recorder.expect_ddp:
        import hashlib
        checksum=hashlib.sha256()
        for name,param in trainer.accelerator.unwrap_model(trainer.model_wrapped).named_parameters():
            if param.requires_grad:
                checksum.update(name.encode());checksum.update(param.detach().cpu().contiguous().view(torch.uint8).numpy().tobytes())
        checksums=[None]*torch.distributed.get_world_size();torch.distributed.all_gather_object(checksums,checksum.hexdigest())
        assert len(set(checksums))==1,'Distributed adapters diverged across ranks.'
        if trainer.is_world_process_zero():save(output/'distributed_sync.actual.json',dict(world_size=len(checksums),identical_trainable_parameters=True,rank_sha256=checksums))
    if cfg.get('record_example_coverage'):
        local=sorted(getattr(trainer,'train_seen_indices',set()))
        if torch.distributed.is_initialized():
            all_indices=[None]*torch.distributed.get_world_size();torch.distributed.all_gather_object(all_indices,local)
        else:all_indices=[local]
        if trainer.is_world_process_zero():
            seen=set().union(*(set(x) for x in all_indices))
            save(output/'data_coverage.actual.json',dict(train_file=cfg['train_file'],train_file_sha256=digest((ROOT/cfg['train_file']).read_bytes()),
                dataset_examples=len(train),unique_examples_seen=len(seen),all_training_examples_seen=seen==set(range(len(train))),
                rank_unique_counts=[len(x) for x in all_indices],observed_indices=sorted(seen),epoch=trainer.state.epoch))
    if plugin:plugin.set_state_dict_type('FULL_STATE_DICT')
    trainer.save_model(str(output/'adapter'));trainer.save_state()
    if trainer.is_world_process_zero():
        tok.save_pretrained(output/'adapter');save(output/'run_config.json',cfg)
        save(output/'metrics.json',dict(**result.metrics,smoke=a.smoke))
        save(output/'training_summary.json',dict(global_step=trainer.state.global_step,
            best_model_checkpoint=trainer.state.best_model_checkpoint,best_metric=trainer.state.best_metric,
            train_examples=len(train),dev_examples=len(dev),smoke=a.smoke,
            trainable_parameters=trainable_count,
            log_history=trainer.state.log_history))
    if a.smoke:
        ev=trainer.evaluate();save(output/'smoke_evaluation.json',ev)
    print('Training complete',output,flush=True)
    if torch.distributed.is_available() and torch.distributed.is_initialized():
        torch.distributed.barrier();torch.distributed.destroy_process_group()
if __name__=='__main__':main()
