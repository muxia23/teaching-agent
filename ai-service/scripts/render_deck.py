"""Render editable PPTX and keep teacher-only answers exclusively in slide notes."""
import argparse
import json
from pathlib import Path


def render(deck, output):
    from pptx import Presentation
    from pptx.util import Inches, Pt
    from pptx.dml.color import RGBColor
    from jsonschema import validate
    from common import ROOT
    schema=json.loads((ROOT/'contracts/product_schemas.json').read_text())['SlideSpec.v1']
    validate(deck,schema)
    prs=Presentation()
    prs.slide_width=Inches(13.333);prs.slide_height=Inches(7.5)
    for page in deck['slides']:
        slide=prs.slides.add_slide(prs.slide_layouts[6])
        title=slide.shapes.add_textbox(Inches(.6),Inches(.3),Inches(12.1),Inches(.65))
        title.name=page['slide_id']+':title'
        title.text_frame.paragraphs[0].text=page['title']
        title.text_frame.paragraphs[0].font.size=Pt(30)
        visible=[e for e in sorted(page['elements'],key=lambda e:e['order']) if e['visibility']=='public']
        height=min(1.4,5.9/max(1,len(visible)))
        notes=['slide_id: '+page['slide_id']]
        for i,e in enumerate(visible):
            box=slide.shapes.add_textbox(Inches(.7),Inches(1.15+i*height),Inches(11.9),Inches(height))
            box.name=e['element_id'];box.text_frame.word_wrap=True
            content=e['content']
            if isinstance(content,list):content='\n'.join(str(v) for v in content)
            elif not isinstance(content,str):content=json.dumps(content,ensure_ascii=False)
            box.text_frame.text=content
            for paragraph in box.text_frame.paragraphs:
                paragraph.font.size=Pt(e['style']['font_size'])
                paragraph.font.color.rgb=RGBColor.from_string(e['style']['color'].lstrip('#'))
                if e['kind']=='code':paragraph.font.name='Consolas'
            if e['evidence_ids']:notes.append(e['element_id']+' sources: '+', '.join(e['evidence_ids']))
        for e in page['elements']:
            if e['visibility']=='teacher':
                notes.append(e['element_id']+' '+e['role']+': '+str(e['content']))
        slide.notes_slide.notes_text_frame.text='\n'.join(notes)
    output=Path(output);output.parent.mkdir(parents=True,exist_ok=True)
    prs.save(output)
    return output


if __name__=='__main__':
    p=argparse.ArgumentParser();p.add_argument('--deck',type=Path,required=True);p.add_argument('--output',type=Path,required=True)
    a=p.parse_args();print(render(json.loads(a.deck.read_text()),a.output))
