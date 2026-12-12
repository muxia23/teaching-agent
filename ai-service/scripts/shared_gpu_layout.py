"""Keep the embedding-heavy shared GPU1 light; identical BF16 math on four H100s."""


def qwen32b_map():
    mapping={'model.embed_tokens':0,'model.norm':3,'lm_head':3}
    bounds=[(0,17,0),(17,29,1),(29,47,2),(47,64,3)]
    for begin,end,device in bounds:
        for layer in range(begin,end):mapping[f'model.layers.{layer}']=device
    return mapping
