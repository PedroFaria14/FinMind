import { Component } from '@angular/core';
import { FinanceCatalog } from '../finance/catalog';

@Component({ selector: 'app-categories', imports: [FinanceCatalog], template: '<app-finance-catalog kind="category" />' })
export class Categories {}
