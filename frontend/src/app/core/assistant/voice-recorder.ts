import { Injectable, signal } from '@angular/core';
import { pcmWav } from './audio-models';

export class VoiceCancelled extends Error {}

/** Component-scoped recorder; release tracks immediately, including late permission grants. */
@Injectable()
export class VoiceRecorder {
  readonly recording = signal(false); readonly opening = signal(false);
  private stream?: MediaStream; private recorder?: MediaRecorder; private decoder?: AudioContext;
  private timer?: ReturnType<typeof setTimeout>; private reject?: (error: Error) => void; private generation = 0;
  available(): boolean { return !!globalThis.navigator?.mediaDevices?.getUserMedia && typeof MediaRecorder !== 'undefined' && typeof AudioContext !== 'undefined' && typeof OfflineAudioContext !== 'undefined'; }
  async record(): Promise<Blob> {
    this.cancel(); const generation = this.generation; this.opening.set(true);
    if (!this.available()) { this.opening.set(false); throw new Error('Gravação não suportada. Envie um WAV ou digite a mensagem.'); }
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ audio: { channelCount: { ideal: 1 }, echoCancellation: true }, video: false });
      if (generation !== this.generation) { stream.getTracks().forEach(track => track.stop()); throw new VoiceCancelled(); }
      this.stream = stream;
      const mime = ['audio/webm;codecs=opus', 'audio/ogg;codecs=opus', 'audio/mp4'].find(value => MediaRecorder.isTypeSupported(value));
      const recorder = new MediaRecorder(stream, { ...(mime ? { mimeType: mime } : {}), audioBitsPerSecond: 64000 }); this.recorder = recorder;
      const chunks: Blob[] = []; let size = 0;
      const result = new Promise<Blob>((resolve, reject) => {
        this.reject = reject;
        recorder.ondataavailable = event => {
          if (generation !== this.generation || !event.data.size) return;
          size += event.data.size;
          if (size > 8_000_000) { reject(new Error('Gravação excedeu o limite local. Use um áudio mais curto.')); this.releaseCapture(); return; }
          chunks.push(event.data);
        };
        recorder.onerror = () => reject(new Error('Não foi possível gravar. Envie um WAV ou digite a mensagem.'));
        recorder.onstop = () => generation === this.generation ? resolve(new Blob(chunks, { type: recorder.mimeType })) : reject(new VoiceCancelled());
      });
      // Avoid an unhandled rejection if start() itself throws before the awaiting continuation.
      void result.catch(() => {});
      recorder.start(250); this.opening.set(false); this.recording.set(true);
      this.timer = setTimeout(() => this.stop(), 60000);
      return await result;
    } finally { if (generation === this.generation) this.releaseCapture(); }
  }
  stop(): void { if (this.recorder?.state === 'recording') this.recorder.stop(); this.stream?.getTracks().forEach(track => track.stop()); this.recording.set(false); }
  async normalize(blob: Blob): Promise<Blob> {
    const generation = this.generation; const decoder = new AudioContext(); this.decoder = decoder;
    try {
      const decoded = await decoder.decodeAudioData(await blob.arrayBuffer());
      if (generation !== this.generation) throw new VoiceCancelled();
      if (decoded.duration < 1 || decoded.duration > 61 || decoded.numberOfChannels > 2) throw new Error('Grave de 1 a 60 segundos e tente novamente.');
      // A recorder stop event can arrive slightly late; never include more than 60 seconds.
      const render = new OfflineAudioContext(1, Math.min(960000, Math.floor(decoded.duration * 16000)), 16000);
      const source = render.createBufferSource(); source.buffer = decoded; source.connect(render.destination); source.start();
      const normalized = await render.startRendering();
      if (generation !== this.generation) throw new VoiceCancelled();
      return pcmWav(normalized.getChannelData(0));
    } finally { if (decoder.state !== 'closed') await decoder.close().catch(() => {}); if (this.decoder === decoder) this.decoder = undefined; }
  }
  cancel(): void {
    this.generation++; this.reject?.(new VoiceCancelled()); this.reject = undefined; this.releaseCapture();
    const decoder = this.decoder; this.decoder = undefined; if (decoder && decoder.state !== 'closed') void decoder.close().catch(() => {});
  }
  private releaseCapture(): void {
    clearTimeout(this.timer); this.timer = undefined;
    if (this.recorder) { this.recorder.ondataavailable = null; this.recorder.onerror = null; this.recorder.onstop = null; if (this.recorder.state !== 'inactive') this.recorder.stop(); }
    this.stream?.getTracks().forEach(track => track.stop()); this.recorder = undefined; this.stream = undefined; this.reject = undefined;
    this.recording.set(false); this.opening.set(false);
  }
}
