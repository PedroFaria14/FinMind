import { Component, input, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { Pagination } from '../../core/finance/finance-models';

@Component({
  selector: 'app-page-controls', imports: [MatButtonModule],
  template: `
    <nav [attr.aria-label]="label() + ' — paginação'">
      <button mat-button type="button" [disabled]="disabled() || meta().page === 0"
        [attr.aria-label]="label() + ' — página anterior'" (click)="pageChange.emit(meta().page - 1)">Anterior</button>
      <span>Página {{ meta().page + 1 }} de {{ meta().totalPages || 1 }} · {{ meta().totalItems }} {{ meta().totalItems === 1 ? 'registro' : 'registros' }}</span>
      <button mat-button type="button" [disabled]="disabled() || meta().page + 1 >= meta().totalPages"
        [attr.aria-label]="label() + ' — próxima página'" (click)="pageChange.emit(meta().page + 1)">Próxima</button>
    </nav>`,
  styles: `nav { display:flex; align-items:center; flex-wrap:wrap; gap:.5rem; margin-block:.75rem; }
    button { min-height:44px; } span { font-size:.875rem; color:#46594e; }`,
})
export class PageControls {
  readonly meta = input.required<Pagination>();
  readonly label = input('Lista');
  readonly disabled = input(false);
  readonly pageChange = output<number>();
}
