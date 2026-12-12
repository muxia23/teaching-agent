"""Compact publication figures for the EduWave reports.

Style: figures4papers scientific-figure-making, using its blue/neutral palette,
minimal spines, editable vector text, and 300-dpi raster exports.
Numerical inputs are read directly from the packaged evaluation files.
The original training-loss plotting code is retained.
"""
import json
from pathlib import Path
import numpy as np
import matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt
from matplotlib.ticker import FuncFormatter
from common import ROOT, read, save

OUT=ROOT/'outputs/full_scale/figures'
BLUE='#0F4D92'; TEAL='#42949E'; GRAY='#CFCECE'; GREEN='#8BCF8B'


def make_figures():
    OUT.mkdir(parents=True, exist_ok=True)
    plt.rcParams.update({'font.family':'DejaVu Sans','font.size':16,'axes.linewidth':2,
        'axes.spines.top':False,'axes.spines.right':False,'legend.frameon':False,
        'svg.fonttype':'none','pdf.fonttype':42})
    figures=[]
    def export(fig,name,caption,sources,compact=False):
        if not compact:
            fig.tight_layout(pad=1.4)
        files=[]
        for extension in ['png','pdf','svg']:
            path=OUT/(name+'.'+extension)
            fig.savefig(path,dpi=300,bbox_inches='tight',facecolor='white')
            files.append(str(path.relative_to(ROOT)))
        plt.close(fig)
        figures.append({'name':name,'caption':caption,'files':files,'sources':sources})
    for stage,name,title in [('sft_base','T01_foundation','Foundation LoRA'),('sft_product','T02_product','Product LoRA'),('rm','T03_reward','Conditional reward model')]:
        source=ROOT/f'outputs/full_scale/training/{stage}/training_log.jsonl'
        if not source.exists():continue
        rows=[r for r in read(source) if 'loss' in r]
        if not rows:continue
        fig,ax=plt.subplots(figsize=(10,5));x=[r['step'] for r in rows];y=[r['loss'] for r in rows]
        ax.plot(x,y,color=GRAY,lw=1.3,label='Recorded loss')
        if len(rows)>=10:ax.plot(x[9:],np.convolve(y,np.ones(10)/10,mode='valid'),color=BLUE,lw=2.5,label='10-step mean')
        else:ax.plot(x,y,color=BLUE,lw=2)
        complete=(source.parent/'verified_run_summary.json').exists()
        ax.set_title(title+(' - complete run' if complete else ' - training in progress'),fontsize=21,pad=15)
        ax.set_xlabel('Optimizer step');ax.set_ylabel('Training loss');ax.legend()
        export(fig,name,'Actual logged training losses; smoothing is a labelled moving mean.',[str(source.relative_to(ROOT))])

    # Typography is sized for a full-width figure in an A4 report.
    plt.rcParams.update({'font.family':['Arial','Helvetica','DejaVu Sans'],
        'font.size':14,'axes.labelsize':14,'xtick.labelsize':12.5,'ytick.labelsize':12,
        'axes.linewidth':1.2,'axes.edgecolor':'#333333','text.color':'#272727',
        'axes.labelcolor':'#272727','xtick.color':'#4D4D4D','ytick.color':'#4D4D4D',
        'legend.fontsize':12,'axes.titleweight':'bold','axes.titlesize':15})

    def axis_style(ax, maximum, ticks, ylabel):
        ax.set_ylim(0, maximum)
        ax.set_yticks(ticks)
        ax.set_ylabel(ylabel,labelpad=9)
        ax.set_axisbelow(True)
        ax.grid(axis='y',color='#E7E9ED',linewidth=.7)
        ax.tick_params(axis='x',length=0,pad=8)
        ax.tick_params(axis='y',length=3,width=.8)
        ax.spines['left'].set_color('#A0A5AC')
        ax.spines['bottom'].set_color('#A0A5AC')
        ax.margins(x=.22)

    def labels(ax, rectangles, fmt='{:.1f}', size=14):
        for rect in rectangles:
            ax.annotate(fmt.format(rect.get_height()),
                (rect.get_x()+rect.get_width()/2,rect.get_height()),
                xytext=(0,5),textcoords='offset points',ha='center',va='bottom',
                fontsize=size,color='#272727')

    retrieval=ROOT/'validation/retrieval/rows.actual.jsonl'
    if retrieval.exists():
        source=read(retrieval)
        groups=[[r for r in source if r['method']==name] for name in ['ordinary','chapter']]
        assert len(groups[0])==len(groups[1]) and len(groups[0])>0
        completeness=[100*np.mean([r['complete_evidence'] for r in rows]) for rows in groups]
        tokens=[np.mean([r['tokens'] for r in rows]) for rows in groups]
        fig,axes=plt.subplots(1,2,figsize=(11,3.65))
        fig.subplots_adjust(left=.075,right=.99,bottom=.20,top=.84,wspace=.34)
        for ax,values,maximum,ticks,ylabel,title,fmt in [
            (axes[0],completeness,100,[0,25,50,75,100],'Complete-evidence recall (%)',
             '(a) Evidence completeness','{:.1f}%'),
            (axes[1],tokens,1850,[0,500,1000,1500],'Mean evidence tokens',
             '(b) Context usage','{:,.1f}')]:
            axis_style(ax,maximum,ticks,ylabel)
            rects=ax.bar([0,1],values,width=.48,color=[GRAY,BLUE],
                         edgecolor=['#767676',BLUE],linewidth=1)
            labels(ax,rects,fmt)
            ax.set_xticks([0,1],['Ordinary RAG','Chapter RAG'])
            ax.set_title(title,loc='left',pad=18)
        axes[1].yaxis.set_major_formatter(FuncFormatter(lambda v,_:f'{v:,.0f}'))
        export(fig,'R03_evidence_tradeoff',
            'Chapter-evidence retrieval improves evidence completeness while reducing context usage. '
            'Both methods use the same 200 queries and 3,500-token context ceiling.',
            ['validation/retrieval/rows.actual.jsonl'],compact=True)

    metrics=ROOT/'validation/full_scale/metrics.actual.json'
    if metrics.exists():
        m=json.loads(metrics.read_text())
        location={arm:[100*m['product'][arm]['tasks']['locate']['task_success']]+[
            100*m['by_course']['product'][arm][course]['locate']['mean']
            for course in ['algorithms_programming','database_foundations']]
            for arm in ['base','lora']}
        edits=m['editing']
        fig,axes=plt.subplots(1,2,figsize=(11,3.9),gridspec_kw={'width_ratios':[1.5,1]})
        fig.subplots_adjust(left=.07,right=.99,bottom=.23,top=.79,wspace=.30)
        for ax in axes:
            axis_style(ax,100,[0,25,50,75,100],
                       'Location success (%)' if ax is axes[0] else 'Editing completion (%)')
        ax=axes[0];x=np.arange(3);width=.29
        for offset,arm,label,color in [(-.5,'base','Base',GRAY),(.5,'lora','LoRA',BLUE)]:
            rects=ax.bar(x+offset*.32,location[arm],width,
                         color=color,edgecolor='#767676' if arm=='base' else BLUE,
                         linewidth=.85,label=label)
            labels(ax,rects,'{:.1f}',size=12.5)
        ax.set_xticks(x,['Overall','Algorithms','Database'])
        ax.set_title('(a) Locate the requested element',loc='left',pad=36)
        ax.legend(loc='lower left',bbox_to_anchor=(0,1.015),ncol=2,
                  borderaxespad=0,handlelength=1.3,columnspacing=1.6)
        ax.margins(x=.08)
        ax=axes[1]
        rects=ax.bar([0,1],[100*edits[k] for k in ['rewrite_success','patch_success']],
                     width=.48,color=[GRAY,BLUE],edgecolor=['#767676',BLUE],linewidth=1)
        labels(ax,rects,'{:.1f}%',size=14)
        ax.set_xticks([0,1],['Whole-page\nrewrite','Element\npatch'])
        ax.set_title('(b) Apply the requested edit',loc='left',pad=36)
        export(fig,'E08_location_and_editing',
            'Element location and executable editing. (a) Base and LoRA location success overall '
            'and across both courses. (b) Completion of whole-page rewrites and element patches. '
            'Location and editing use 136 and 68 cases, respectively.',
            ['validation/full_scale/metrics.actual.json'],compact=True)

    save(OUT/'index.json',{'figures':figures,'formats':['png','pdf','svg'],
         'data_origin':'Prepared data and actual logged model runs.',
         'style_reference':'https://github.com/ChenLiu-1996/figures4papers'})
    return figures


if __name__=='__main__':
    print(json.dumps({'figures':len(make_figures())}))
