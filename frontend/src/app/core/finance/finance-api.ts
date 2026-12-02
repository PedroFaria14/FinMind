import { inject, Injectable } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { map, timeout } from 'rxjs';
import { parseCategory, parsePage, parseTransaction, parseWallet, StatementFilter, TransactionInput, TransactionType } from './finance-models';

@Injectable({ providedIn: 'root' })
export class FinanceApi {
  private readonly http = inject(HttpClient);
  wallets(page = 0) {
    return this.http.get<unknown>('/api/wallets', { params: { page, size: 20 } })
      .pipe(timeout(15_000), map(value => parsePage(value, parseWallet)));
  }
  wallet(id: string) {
    return this.http.get<unknown>(`/api/wallets/${encodeURIComponent(id)}`).pipe(timeout(15_000), map(parseWallet));
  }
  createWallet(name: string) {
    return this.http.post<unknown>('/api/wallets', { name: name.trim() }).pipe(timeout(15_000), map(parseWallet));
  }
  categories(page = 0, type?: TransactionType) {
    let params = new HttpParams().set('page', page).set('size', 20);
    if (type) params = params.set('type', type);
    return this.http.get<unknown>('/api/categories', { params }).pipe(timeout(15_000), map(value => parsePage(value, parseCategory)));
  }
  createCategory(name: string, type: TransactionType) {
    return this.http.post<unknown>('/api/categories', { name: name.trim(), type }).pipe(timeout(15_000), map(parseCategory));
  }
  transactions(page = 0, filter: StatementFilter = {}) {
    let params = new HttpParams().set('page', page).set('size', 20);
    for (const [key, value] of Object.entries(filter)) if (value) params = params.set(key, value);
    return this.http.get<unknown>('/api/transactions', { params }).pipe(timeout(15_000), map(value => parsePage(value, parseTransaction)));
  }
  createTransaction(input: TransactionInput, key: string) {
    // Deliberately no automatic POST retry: the caller owns and reuses the operation's key.
    return this.http.post<unknown>('/api/transactions', input, { headers: { 'Idempotency-Key': key } })
      .pipe(timeout(15_000), map(parseTransaction));
  }
}
