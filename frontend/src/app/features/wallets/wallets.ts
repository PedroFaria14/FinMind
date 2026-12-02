import { Component } from '@angular/core';
import { FinanceCatalog } from '../finance/catalog';

@Component({ selector: 'app-wallets', imports: [FinanceCatalog], template: '<app-finance-catalog kind="wallet" />' })
export class Wallets {}
