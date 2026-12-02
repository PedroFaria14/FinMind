import { Routes } from '@angular/router';
import { authGuard } from './core/auth/auth-guard';

export const routes: Routes = [
  {
    path: '',
    pathMatch: 'full',
    title: 'Lumora AI — Em desenvolvimento',
    loadComponent: () => import('./features/home/home').then((module) => module.Home),
  },
  {
    path: 'login', title: 'Entrar — Lumora AI', data: { mode: 'login' },
    loadComponent: () => import('./features/auth/auth-page').then((module) => module.AuthPage),
    runGuardsAndResolvers: 'paramsOrQueryParamsChange',
  },
  {
    path: 'register', title: 'Criar conta — Lumora AI', data: { mode: 'register' },
    loadComponent: () => import('./features/auth/auth-page').then((module) => module.AuthPage),
  },
  {
    path: 'account', title: 'Minha conta — Lumora AI', canActivate: [authGuard],
    loadComponent: () => import('./features/account/account').then((module) => module.Account),
  },
  {
    path: 'wallets', title: 'Carteiras — Lumora AI', canActivate: [authGuard],
    loadComponent: () => import('./features/wallets/wallets').then(module => module.Wallets),
  },
  {
    path: 'categories', title: 'Categorias — Lumora AI', canActivate: [authGuard],
    loadComponent: () => import('./features/categories/categories').then(module => module.Categories),
  },
  {
    path: 'transactions', title: 'Extrato — Lumora AI', canActivate: [authGuard],
    loadComponent: () => import('./features/transactions/transactions').then(module => module.Transactions),
  },
  {
    path: 'assistant', title: 'Assistente — Lumora AI', canActivate: [authGuard],
    loadComponent: () => import('./features/assistant/assistant').then(module => module.Assistant),
  },
  { path: '**', redirectTo: '' },
];
