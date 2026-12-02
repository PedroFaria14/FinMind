// Development-only reproducible fixture. Production never executes FFmpeg or local TTS.
import { spawnSync } from 'node:child_process';
import { writeFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
const output = spawnSync('ffmpeg', ['-hide_banner', '-loglevel', 'error', '-f', 'lavfi', '-i',
  'flite=text=This is a fixed demonstration audio. It is not the response to your command.:voice=slt',
  '-ar', '22050', '-ac', '1', '-codec:a', 'libmp3lame', '-b:a', '32k', '-f', 'mp3', 'pipe:1'], { maxBuffer: 2_000_000 });
if (output.status !== 0) throw new Error('FFmpeg fixture generation failed');
const target = fileURLToPath(new URL('../src/main/resources/audio-demo.mp3.base64', import.meta.url));
writeFileSync(target, output.stdout.toString('base64') + '\n');
console.log(`Generated fixed demonstration fixture: ${output.stdout.length} bytes`);
