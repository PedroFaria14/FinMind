import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import { App } from './app';

describe('App', () => {
  it('identifies the development stage and provides a skip link', async () => {
    await TestBed.configureTestingModule({
      imports: [App],
      providers: [provideRouter([]), provideHttpClient()],
    }).compileComponents();
    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    const page = fixture.nativeElement as HTMLElement;

    expect(page.textContent).toContain('Em desenvolvimento · Etapa 5');
    expect(page.querySelector('.skip-link')?.getAttribute('href')).toBe('#main-content');
    expect(page.querySelector('main')?.id).toBe('main-content');
  });
});
