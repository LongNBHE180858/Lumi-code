import fs from 'node:fs/promises';
import { FileBlob, PresentationFile } from '@oai/artifact-tool';

const source = process.argv[2] || 'D:/9/DA/code/Tài liệu/Final_Lumi_Chapter6.pptx';
const out = 'D:/9/DA/code/.codex-tmp/ch6deck';
const pres = await PresentationFile.importPptx(await FileBlob.load(source));
console.log('slide_count', pres.slides.items.length);
for (const i of [29, 30, 31]) {
  const slide = pres.slides.items[i];
  const blob = await pres.export({ slide, format: 'png', scale: 1 });
  await fs.writeFile(`${out}/final-${String(i+1).padStart(2,'0')}.png`, new Uint8Array(await blob.arrayBuffer()));
  console.log('rendered', i+1);
}
