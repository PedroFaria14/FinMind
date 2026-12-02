import { VoiceCancelled, VoiceRecorder } from './voice-recorder';
import { validateWav } from './audio-models';

class FakeRecorder {
  static isTypeSupported() { return true; }
  static last: FakeRecorder;
  state = 'inactive'; mimeType = 'audio/webm';
  ondataavailable: ((event: { data: Blob }) => void) | null = null;
  onstop: (() => void) | null = null; onerror: (() => void) | null = null;
  constructor() { FakeRecorder.last = this; }
  start() { this.state = 'recording'; }
  stop() { this.state = 'inactive'; this.ondataavailable?.({ data: new Blob(['recorded']) }); this.onstop?.(); }
}
describe('Browser microphone lifecycle', () => {
  const stop = vi.fn(), stream = { getTracks: () => [{ stop }] } as unknown as MediaStream;
  let recorder: VoiceRecorder;
  beforeEach(() => {
    vi.useFakeTimers(); stop.mockClear();
    vi.stubGlobal('MediaRecorder', FakeRecorder); vi.stubGlobal('AudioContext', class {}); vi.stubGlobal('OfflineAudioContext', class {});
    vi.stubGlobal('navigator', { mediaDevices: { getUserMedia: vi.fn().mockResolvedValue(stream) } }); recorder = new VoiceRecorder();
  });
  afterEach(() => { recorder.cancel(); vi.useRealTimers(); vi.unstubAllGlobals(); });
  it('stops microphone tracks when recording stops normally', async () => {
    const result = recorder.record(); await Promise.resolve(); expect(recorder.recording()).toBe(true);
    recorder.stop(); expect((await result).size).toBeGreaterThan(0); expect(stop).toHaveBeenCalled(); expect(recorder.recording()).toBe(false); expect(vi.getTimerCount()).toBe(0);
  });
  it('automatically stops at 60 seconds without keeping a live stream or timer', async () => {
    const result = recorder.record(); await Promise.resolve(); await vi.advanceTimersByTimeAsync(60000);
    expect((await result).size).toBeGreaterThan(0); expect(stop).toHaveBeenCalled(); expect(vi.getTimerCount()).toBe(0);
  });
  it('cancels an active recorder and discards its delayed result', async () => {
    const result = recorder.record(); const rejection = expect(result).rejects.toBeInstanceOf(VoiceCancelled); await Promise.resolve();
    recorder.cancel(); await rejection; expect(stop).toHaveBeenCalled(); expect(FakeRecorder.last.onstop).toBeNull(); expect(vi.getTimerCount()).toBe(0);
  });
  it('releases a stream granted after the screen was cancelled or destroyed', async () => {
    let grant!: (stream: MediaStream) => void;
    vi.mocked(navigator.mediaDevices.getUserMedia).mockReturnValue(new Promise(resolve => { grant = resolve; }));
    const result = recorder.record(); const rejection = expect(result).rejects.toBeInstanceOf(VoiceCancelled);
    recorder.cancel(); grant(stream); await rejection; expect(stop).toHaveBeenCalled(); expect(recorder.recording()).toBe(false);
  });
  it('handles permission refusal with no retained timer or stream', async () => {
    vi.mocked(navigator.mediaDevices.getUserMedia).mockRejectedValue(new DOMException('denied', 'NotAllowedError'));
    await expect(recorder.record()).rejects.toThrow(); expect(recorder.opening()).toBe(false); expect(vi.getTimerCount()).toBe(0);
  });
  it('bounds local encoded bytes and releases the microphone on overflow', async () => {
    const result = recorder.record(); const rejected = expect(result).rejects.toThrow('limite local'); await Promise.resolve();
    FakeRecorder.last.ondataavailable?.({ data: new Blob([new Uint8Array(8_000_001)]) }); await rejected;
    expect(stop).toHaveBeenCalled(); expect(recorder.recording()).toBe(false); expect(vi.getTimerCount()).toBe(0);
  });
  it('resamples to 16k mono and closes the decoding context after conversion', async () => {
    const close = vi.fn().mockResolvedValue(undefined), construct = vi.fn();
    vi.stubGlobal('AudioContext', class { state = 'running'; decodeAudioData = vi.fn().mockResolvedValue({ duration: 1.2, numberOfChannels: 2 }); close = close; });
    vi.stubGlobal('OfflineAudioContext', class {
      constructor(channels: number, length: number, rate: number) { construct(channels, length, rate); }
      destination = {}; createBufferSource() { return { buffer: null, connect: vi.fn(), start: vi.fn() }; }
      startRendering() { return Promise.resolve({ getChannelData: () => new Float32Array(19200) }); }
    });
    const wav = await recorder.normalize(new Blob(['encoded'])); expect(construct).toHaveBeenCalledWith(1, 19200, 16000);
    const awaitBuffer = await wav.arrayBuffer(); expect(() => validateWav(awaitBuffer)).not.toThrow(); expect(close).toHaveBeenCalledOnce();
  });
  it('closes the decoder when conversion fails and ignores a cancelled late decode', async () => {
    const close = vi.fn().mockResolvedValue(undefined);
    vi.stubGlobal('AudioContext', class { state = 'running'; decodeAudioData = vi.fn().mockRejectedValue(new Error('bad codec')); close = close; });
    await expect(recorder.normalize(new Blob(['bad']))).rejects.toThrow('bad codec'); expect(close).toHaveBeenCalledOnce(); close.mockClear();
    let resolve!: (buffer: { duration: number; numberOfChannels: number }) => void;
    const decode = vi.fn().mockImplementation(() => new Promise(value => { resolve = value; }));
    vi.stubGlobal('AudioContext', class { state = 'running'; decodeAudioData = decode; close() { this.state = 'closed'; return close(); } });
    const result = recorder.normalize(new Blob(['encoded'])); const rejected = expect(result).rejects.toBeInstanceOf(VoiceCancelled);
    await vi.waitFor(() => expect(decode).toHaveBeenCalled()); recorder.cancel(); resolve({ duration: 1, numberOfChannels: 1 }); await rejected;
    expect(close).toHaveBeenCalledOnce();
  });
});
