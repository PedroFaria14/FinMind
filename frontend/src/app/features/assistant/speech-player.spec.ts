import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { SpeechPlayer } from './speech-player';
import { AssistantCommand } from '../../core/assistant/assistant-models';
import { pcmWav } from '../../core/assistant/audio-models';

const command: AssistantCommand = { commandId: '33333333-3333-4333-8333-333333333333', status: 'ANSWERED', intent: 'BALANCE', mode: 'MOCK', timeZone: 'UTC',
  message: 'Consulta realizada.', createdAt: '2026-12-02T12:00:00Z', speechAvailable: true };
describe('Speech playback lifecycle', () => {
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] }); http = TestBed.inject(HttpTestingController);
    vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:local-demo'); vi.spyOn(URL, 'revokeObjectURL').mockImplementation(() => {});
    vi.spyOn(HTMLMediaElement.prototype, 'pause').mockImplementation(() => {}); vi.spyOn(HTMLMediaElement.prototype, 'load').mockImplementation(() => {});
  });
  afterEach(() => { http.verify(); vi.restoreAllMocks(); });
  async function render(value = command) {
    const fixture = TestBed.createComponent(SpeechPlayer); fixture.componentRef.setInput('command', value); await fixture.whenStable();
    return { fixture, root: fixture.nativeElement as HTMLElement };
  }
  it('only requests speech by owned command reference and never autoplays', async () => {
    const { fixture, root } = await render(); root.querySelector('button')!.click(); root.querySelector('button')!.click();
    const request = http.expectOne('/api/assistant/speech'); expect(request.request.body).toEqual({ commandId: command.commandId, providerConsent: false });
    request.flush(new Blob(['mp3-fixture'], { type: 'audio/mpeg' }), { headers: { 'X-Assistant-Mode': 'MOCK', 'X-Audio-Simulated': 'true' } }); await fixture.whenStable();
    const audio = root.querySelector('audio')!; expect(audio).not.toBeNull(); expect(audio.controls).toBe(true); expect(audio.autoplay).toBe(false);
    fixture.destroy(); expect(URL.revokeObjectURL).toHaveBeenCalledWith('blob:local-demo'); expect(HTMLMediaElement.prototype.pause).toHaveBeenCalled();
  });
  it.each(['OPENAI', 'GEMINI'] as const)('requires separate consent for %s speech, not chat consent', async mode => {
    const { fixture, root } = await render({ ...command, mode }); root.querySelector('button')!.click(); await fixture.whenStable();
    expect(root.textContent).toContain(mode === 'GEMINI' ? 'Google Gemini' : 'OpenAI');
    http.expectNone('/api/assistant/speech'); expect(root.textContent).toContain('Autorize separadamente');
    const consent = root.querySelector<HTMLInputElement>('input[type=checkbox]')!; consent.checked = true; consent.dispatchEvent(new Event('change')); await fixture.whenStable();
    root.querySelector('button')!.click(); const request = http.expectOne('/api/assistant/speech'); expect(request.request.body.providerConsent).toBe(true);
    request.flush(new Blob(['{"code":"ASSISTANT_PROVIDER_UNAVAILABLE"}'], { type: 'application/problem+json' }), { status: 503, statusText: 'Unavailable' }); await fixture.whenStable();
    expect(consent.checked).toBe(false); expect(root.textContent).toContain('confirmação anterior'); http.expectNone(value => value.url.endsWith('/confirm'));
  });
  it('validates Gemini WAV before creating a playback URL and still never autoplays', async () => {
    const { fixture, root } = await render({ ...command, mode: 'GEMINI' });
    const consent = root.querySelector<HTMLInputElement>('input[type=checkbox]')!;
    consent.checked = true; consent.dispatchEvent(new Event('change')); await fixture.whenStable();
    root.querySelector('button')!.click();
    const bytes = await pcmWav(new Float32Array(16000)).arrayBuffer(), view = new DataView(bytes);
    view.setUint32(24, 24000, true); view.setUint32(28, 48000, true);
    http.expectOne('/api/assistant/speech').flush(new Blob([bytes], { type: 'audio/wav' }), {
      headers: { 'X-Assistant-Mode': 'GEMINI', 'X-Audio-Simulated': 'false' },
    });
    await fixture.whenStable();
    await vi.waitFor(() => { fixture.detectChanges(); expect(root.querySelector('audio')).not.toBeNull(); });
    expect(root.querySelector('audio')!.autoplay).toBe(false);
    fixture.destroy(); expect(URL.revokeObjectURL).toHaveBeenCalledWith('blob:local-demo');
  });
  it('cancels stale pending speech when the command changes state', async () => {
    const { fixture, root } = await render(); root.querySelector('button')!.click(); const request = http.expectOne('/api/assistant/speech');
    fixture.componentRef.setInput('command', { ...command, status: 'EXPIRED', speechAvailable: false }); await fixture.whenStable();
    expect(request.cancelled).toBe(true); expect(root.querySelector('audio')).toBeNull(); expect(URL.createObjectURL).not.toHaveBeenCalled();
  });
  it('revokes an existing URL when a confirmation starts and keeps failures separate from financial state', async () => {
    const { fixture, root } = await render(); root.querySelector('button')!.click();
    http.expectOne('/api/assistant/speech').flush(new Blob(['mp3'], { type: 'audio/mpeg' }), { headers: { 'X-Assistant-Mode': 'MOCK', 'X-Audio-Simulated': 'true' } }); await fixture.whenStable();
    fixture.componentRef.setInput('disabled', true); await fixture.whenStable(); expect(URL.revokeObjectURL).toHaveBeenCalledWith('blob:local-demo'); expect(root.querySelector('audio')).toBeNull();
  });
});
