import fs from 'node:fs/promises';
import { FileBlob, PresentationFile } from '@oai/artifact-tool';

const source = 'C:/Users/Long0/Downloads/Final_Lumi.pptx';
const out = 'D:/9/DA/code/.codex-tmp/ch6deck';
const pres = await PresentationFile.importPptx(await FileBlob.load(source));
console.log('slide_count', pres.slides.items.length);
for (const i of [2, 18, 19, 20, 21, 22, 23, 24, 25, 26, 27, 28, 29]) {
  const slide = pres.slides.items[i];
  if (!slide) continue;
  const blob = await pres.export({ slide, format: 'png', scale: 1 });
  await fs.writeFile(`${out}/slide-${String(i+1).padStart(2,'0')}.png`, new Uint8Array(await blob.arrayBuffer()));
  console.log('rendered',i+1);
}
