#!/usr/bin/env python3
"""Import visually reviewed, byte-pinned original PNGs; no app build."""
import hashlib,json,pathlib,struct,subprocess,tempfile,zipfile
root=pathlib.Path(__file__).resolve().parents[2]
manifest=json.loads((root/'.github/scripts/nooir-guide-reviewed-images.json').read_text())
docs=root/'docs'
def sha(data): return hashlib.sha256(data).hexdigest()
def image(directory,name,caption,width=760):
    src=f"screenshots/{directory}/{name}"
    assert (docs/src).is_file(),src
    return f'**{caption}**\n\n<a href="{src}"><img src="{src}" alt="{caption}" width="{width}"></a>\n'
for row in manifest['archives']:
    dst=docs/'screenshots'/row['directory']
    dst.mkdir(exist_ok=False)
    with tempfile.TemporaryDirectory() as tmp:
        p=pathlib.Path(tmp)/'artifact.zip'
        with p.open('wb') as out:
            subprocess.run(['gh','api',f"repos/toshio2011/mihon-nooir/actions/artifacts/{row['id']}/zip"],stdout=out,check=True)
        assert sha(p.read_bytes())==row['sha256'],row['id']
        with zipfile.ZipFile(p) as z:
            assert z.testzip() is None
            for name,expected in row['images']:
                assert pathlib.PurePosixPath(name).name==name
                data=z.read(name)
                assert sha(data)==expected and data[:8]==b'\x89PNG\r\n\x1a\n',name
                assert data[12:16]==b'IHDR'
                w,h=struct.unpack('>II',data[16:24])
                assert 0<w<=3000 and 0<h<=3000
                (dst/name).write_bytes(data)
        (dst/'SHA256SUMS').write_text(''.join(f'{digest}  {name}\n' for name,digest in row['images']),encoding='utf-8')
        (dst/'PROVENANCE.txt').write_text(row['provenance']+'\nArtifact: '+str(row['id'])+'\nRun: '+str(row['run'])+'\nOuter SHA-256: '+row['sha256']+'\n',encoding='utf-8')
def append(file,heading,body):
    p=docs/file
    s=p.read_text(encoding='utf-8')
    assert heading not in s
    p.write_text(s.rstrip()+'\n\n'+heading+'\n\n'+body.rstrip()+'\n',encoding='utf-8')
w='compose-reviewed-202612'
r='rendering-output-reviewed-202612'
note='*Real earlier Compose captures from [run 46885801017](https://github.com/toshio2011/mihon-nooir/actions/runs/46885801017), synthetic test library. These demonstrate actual reader controls before final rebranding; not screenshots of the retained Windows candidate.*\n\n'
append('READING.md','## Visual examples: Windows reader modes',note+
       image(w,'compose-library.png','Library search, sorting and unread filter')+'\n'+
       image(w,'compose-reader-double-page.png','Double-page view — two pages side by side')+'\n'+
       image(w,'compose-reader-continuous.png','Continuous view — scroll vertically')+'\n'+
       image(w,'compose-reader-continuous-zoom.png','Continuous view at 110% zoom')+'\n'+
       image(w,'compose-reader-fullscreen.png','Fullscreen view — normal navigation chrome hidden')+
       '\nFor current candidate shortcuts and limitations, see the reader section above. Physical touchpad and final branded UI review remain pending.')
append('WINDOWS_COMPOSE_PREVIEW_GUIDE.md','## Reader modes in actual Compose captures',note+
       image(w,'compose-reader-double-page.png','Double-page layout')+'\n'+
       image(w,'compose-reader-continuous.png','Continuous layout')+'\n'+
       image(w,'compose-reader-fullscreen.png','Fullscreen layout'))
append('CONVERSION.md','## Visual comparison: four rendering styles',
       '*Actual output from [desktop CI run 46885800866](https://github.com/toshio2011/mihon-nooir/actions/runs/46885800866), using a synthetic source page. No simulated app UI.*\n\n'+
       image(r,'Nooir_Visual_Source_Synthetic.png','Original synthetic source — gradient and lettering',360)+'\n'+
       image(r,'Nooir_Visual_4Modes_XTC_XTCH.png','Actual XTC (top) and XTCH (bottom): Floyd–Steinberg, Atkinson, Bayer and Threshold',960)+
       '\nThe four columns compare rendering/dithering styles, not Page, Row by Row or Panel by Panel. XTC is monochrome; XTCH retains four gray levels. Preview the same artwork on your target reader before choosing. These results do not establish physical reader appearance or panel segmentation quality.\n\n'+note+
       image(w,'compose-converted-manga-page.png','Actual converted manga page in the Windows saved-book viewer')+'\n'+
       image(w,'selected-chapter-live-preview.png','Renderer output from the selected-chapter sample test (not the live-preview dialog)',360))
append('SCREENSHOT_COVERAGE.md','## Additional reviewed visual assets',
       'Imported original PNGs with verified outer artifact and individual SHA-256 identities. [Reading](READING.md#visual-examples-windows-reader-modes) now includes real earlier Compose library search, double-page, continuous, zoom and fullscreen captures. [Conversion](CONVERSION.md#visual-comparison-four-rendering-styles) includes an actual four-style XTC/XTCH comparison, original synthetic source and sample renderer output. These close earlier illustrative reader-mode/rendering gaps, not fresh candidate-branding, Android chapter selection, live-preview controls or panel-segmentation screenshot gaps. New accepted-binary capture artifacts must be visually reviewed before embedding.')
print('PASS: imported',sum(len(r['images']) for r in manifest['archives']),'reviewed original PNG files and updated four guides')
