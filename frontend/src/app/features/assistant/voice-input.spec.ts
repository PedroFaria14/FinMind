import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { VoiceInput } from './voice-input';
import { VoiceRecorder } from '../../core/assistant/voice-recorder';
import { pcmWav } from '../../core/assistant/audio-models';

describe('Editable voice input', () => {
  let http: HttpTestingController;
  const recorder = { available: () => true, recording: signal(false), opening: signal(false), record: vi.fn(), normalize: vi.fn(), stop: vi.fn(), cancel: vi.fn() };
  beforeEach(() => {
    vi.clearAllMocks();
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    TestBed.overrideComponent(VoiceInput, { set: { providers: [{ provide: VoiceRecorder, useValue: recorder }] } });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());
  async function render(mode = 'MOCK') {
    const fixture = TestBed.createComponent(VoiceInput); fixture.componentRef.setInput('available', true); fixture.componentRef.setInput('mode', mode); await fixture.whenStable();
    return { fixture, root: fixture.nativeElement as HTMLElement };
  }
  async function upload(root: HTMLElement, bytes?: ArrayBuffer) {
    const input = root.querySelector<HTMLInputElement>('input[type=file]')!;
    Object.defineProperty(input, 'files', { configurable: true, value: [new File([bytes || await pcmWav(new Float32Array(16000)).arrayBuffer()], 'private-name.wav', { type: 'audio/wav' })] });
    input.dispatchEvent(new Event('change'));
  }
  function button(root: HTMLElement, label: string) { return [...root.querySelectorAll('button')].find(item => item.textContent?.trim() === label)!; }
  it('validates upload locally, requires a click, and only emits edited text on explicit use', async () => {
    const { fixture, root } = await render(), ready = vi.fn(); fixture.componentInstance.textReady.subscribe(ready);
    await upload(root); await fixture.whenStable(); http.expectNone('/api/assistant/transcriptions');
    button(root, 'Transcrever áudio').click();
    const request = http.expectOne('/api/assistant/transcriptions'); expect(request.request.body).toBeInstanceOf(FormData);
    expect((request.request.body as FormData).get('providerConsent')).toBe('false');
    request.flush({ transcript: 'Gastei 45 hoje', mode: 'MOCK', simulated: true }); await fixture.whenStable();
    expect(ready).not.toHaveBeenCalled(); http.expectNone('/api/assistant/chat');
    const text = root.querySelector('textarea')!; text.value = ''; text.dispatchEvent(new Event('input')); await fixture.whenStable(); expect(root.querySelector('textarea')).not.toBeNull();
    text.value = 'Gastei 12 hoje'; text.dispatchEvent(new Event('input')); await fixture.whenStable();
    button(root, 'Usar transcrição na mensagem').click(); expect(ready).toHaveBeenCalledWith('Gastei 12 hoje');
    http.expectNone(value => value.url.endsWith('/confirm'));
  });
  it.each(['OPENAI', 'GEMINI'])('does not send %s transcription without its own consent and resets consent after a failure', async mode => {
    const { fixture, root } = await render(mode); await upload(root); await fixture.whenStable();
    expect(root.textContent).toContain(mode === 'GEMINI' ? 'Google Gemini' : 'OpenAI');
    button(root, 'Transcrever áudio').click(); await fixture.whenStable(); http.expectNone('/api/assistant/transcriptions'); expect(root.textContent).toContain('Autorize o envio deste áudio');
    const consent = root.querySelector<HTMLInputElement>('input[type=checkbox]')!; consent.checked = true; consent.dispatchEvent(new Event('change')); await fixture.whenStable();
    button(root, 'Transcrever áudio').click(); const request = http.expectOne('/api/assistant/transcriptions'); expect(request.request.body.get('providerConsent')).toBe('true');
    request.flush({ code: 'ASSISTANT_PROVIDER_UNAVAILABLE' }, { status: 503, statusText: 'Unavailable' }); await fixture.whenStable();
    expect(consent.checked).toBe(false); expect(root.textContent).toContain('Provedor indisponível');
  });
  it('rejects unsupported uploads without HTTP requests', async () => {
    const { fixture, root } = await render(); await upload(root, new Uint8Array([1, 2, 3]).buffer); await fixture.whenStable();
    expect(root.textContent).toContain('Arquivo inválido'); http.expectNone('/api/assistant/transcriptions');
  });
  it('cancels an external request and clears consent when its provider changes', async () => {
    const { fixture, root } = await render('OPENAI'); await upload(root); await fixture.whenStable();
    const consent = root.querySelector<HTMLInputElement>('input[type=checkbox]')!;
    consent.checked = true; consent.dispatchEvent(new Event('change')); await fixture.whenStable();
    button(root, 'Transcrever áudio').click(); const request = http.expectOne('/api/assistant/transcriptions');
    fixture.componentRef.setInput('mode', 'GEMINI'); await fixture.whenStable();
    expect(request.cancelled).toBe(true); expect(root.querySelector('input[type=checkbox]')).toBeNull();
    http.expectNone('/api/assistant/chat');
  });
  it('cancels an in-flight transcription on destruction and releases the recorder', async () => {
    const { fixture, root } = await render(); await upload(root); await fixture.whenStable(); button(root, 'Transcrever áudio').click();
    const request = http.expectOne('/api/assistant/transcriptions'); fixture.destroy(); expect(request.cancelled).toBe(true); expect(recorder.cancel).toHaveBeenCalled();
  });
  it('keeps typed text available when recording fails or permission is refused', async () => {
    recorder.record.mockRejectedValue(new DOMException('denied', 'NotAllowedError'));
    const { fixture, root } = await render(); button(root, 'Gravar áudio').click(); await fixture.whenStable();
    expect(root.textContent).toContain('Envie um WAV ou digite a mensagem'); http.expectNone('/api/assistant/transcriptions');
  });
});
