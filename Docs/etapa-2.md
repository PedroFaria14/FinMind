# Etapa 2 — Cadastro, login e área autenticada

## Implementação

Versão da aplicação e do contrato: `0.2.0`. Após a consolidação aprovada, a raiz do projeto é
`D:\Estudo_Pedro\java\Projetos\FinMind\FinMind`, no repositório que possui remote `origin`.
Fontes, testes, documentação, configurações e artefatos locais foram movidos para essa raiz.
Os dois diretórios `.git` foram preservados em seus locais originais, sem alterações de
configuração, commits ou sobrescrita de arquivos. A pasta externa agora contém somente
seu `.git` e a pasta do projeto; use o repositório interno para trabalhar e versionar o código.

- `POST /api/auth/register`: cria usuário, retorna `201` com perfil público, sem login automático.
- `POST /api/auth/login`: verifica credenciais e retorna Bearer JWT com validade de 900 segundos.
- `GET /api/users/me`: consulta o usuário identificado pelo token, sem aceitar um proprietário escolhido pelo cliente.
- Angular: `/register`, `/login` e `/account`; rota protegida, interceptor e logout local.
- Sem carteiras, transações, saldos fictícios, administração ou IA nesta etapa.

## Arquitetura e chamadas

```text
Formulário Angular
  → AuthService do frontend
  → HttpClient + interceptor restrito à API local
  → firewall / correlação / rate limiter / Spring Security
  → AuthController + validação do DTO
  → AuthService da aplicação (sem dependências Spring)
  → portas UserRepository, PasswordHasher e AccessTokenIssuer
  → adaptadores JPA / BCrypt / JWT
```

`domain/user` define identidade, papel e política de senha sem importar Spring/JPA.
`application` orquestra os casos de uso por portas. A composição das dependências,
Clock, codificador/validador JWT e filtros fica em `infrastructure`.
Controllers não usam diretamente entidades JPA nem retornam objetos com hash.

## Persistência e concorrência

`V2__create_users.sql` acrescenta `lumora.users`: UUID, e-mail, hash, papel e instante UTC.
A V1 existente foi preservada. Não há backfill, exclusões ou alteração destrutiva.
Flyway aplica migrations e Hibernate somente valida a estrutura.

- Constraint única de e-mail normalizado, além da chave primária por UUID.
- `role` limitado a `USER` no domínio, servidor e constraint do banco.
- Registro usa `INSERT ... ON CONFLICT (email) DO NOTHING` parametrizado via JPA;
  resultado zero vira `USER_EMAIL_ALREADY_EXISTS`.
- O tratamento atômico garante que dois cadastros concorrentes criem apenas um usuário.
- Evitar exceção de unicidade como fluxo normal também evita que PostgreSQL/Hibernate
  registrem o e-mail no texto `DETAIL` do erro.
- BCrypt é executado fora da transação de inserção para não manter uma conexão ocupada durante o KDF.

## Senhas e validação

- BCrypt com custo 12 e salt individual; teste confirma hashes diferentes para a mesma senha.
- Mínimo de 12 code points Unicode, máximo de 72 bytes UTF-8; rejeição explícita em vez de truncamento.
- Unicode malformado (surrogate isolado) é rejeitado para evitar substituição durante a codificação.
- Senhas não são aparadas, convertidas para minúsculas nem normalizadas.
- E-mail recebe `strip` e conversão para minúsculas com `Locale.ROOT`.
- DTO aceita somente `email` e `password`; enviar `role`, IDs ou campos extras resulta em `400`.
- Requisições inválidas incluem detalhes de campo traduzidos, nunca valores rejeitados.
- Login com e-mail inexistente também verifica um hash fictício com custo real;
  resposta pública é a mesma para usuário inexistente e senha incorreta.

Custo 12 foi validado funcionalmente no hardware local, mas não representa um benchmark
de carga para produção. Reavaliar parâmetros, limites globais e capacidade antes de exposição pública.

## JWT e sessão

- HS256 fixo; tokens sem assinatura ou com outro algoritmo são rejeitados.
- Chave obrigatória `JWT_SECRET_BASE64`: no mínimo 32 bytes após decodificação, sem fallback.
- Claims validados: `iss`, `aud`, `sub` UUID canônico, `iat`, `nbf`, `exp` e formato da lista de papéis.
- Duração máxima de 900 segundos; tolerância de relógio de 30 segundos.
- `jti` aleatório distingue logins mesmo quando emitidos no mesmo segundo.
- Tokens não carregam e-mail, senha ou hash. A autorização considera somente o papel permitido.
- O perfil atual ainda é carregado do banco: um usuário inexistente não obtém perfil com token antigo.
- Requisições sem autenticação ou com token inválido recebem `401` e desafio `WWW-Authenticate: Bearer`.
- Recursos não permitidos falham por padrão; autenticação não depende do guard Angular.

O frontend guarda o token somente em memória, valida o formato das respostas e usa
timeout de 10 segundos nas chamadas de autenticação. Verifica expiração por timer
e relógio ao obter o token, inclusive após suspensão de uma aba.
Uma resposta `401` antiga não invalida uma sessão com token mais recente; `403` e `503`
não apagam automaticamente a sessão.

**Limitação aprovada:** recarregar a página exige novo login. Logout remove apenas
estado local; o JWT copiado permanece válido até expirar. Sem refresh token,
revogação, autenticação por cookies ou endpoint de logout no servidor.

## Segurança HTTP, mensagens e logs

- Sessão HTTP stateless, sem form login/HTTP Basic do Spring e sem autenticação por cookies.
- CSRF desabilitado somente nesse modelo de Bearer em header; revisar se forem introduzidos cookies autenticadores.
- Sem CORS permissivo; o proxy Angular continua exclusivo do desenvolvimento.
- Headers de segurança do Spring, `Cache-Control` com `no-store` e proteção contra frames.
- Apenas health GET público e cadastro/login POST públicos; perfil exige papel `USER`.
- Filtros de autenticação e rejeições do firewall usam o mesmo `ProblemDetail` do MVC.
- Português por padrão, inglês por `Accept-Language`; filtros resolvem o locale antes do MVC.
- `X-Correlation-ID` executa antes da segurança e aparece também em erros `401`/`429`.
- Logs estruturados em inglês, sem corpo de requisição, credenciais, tokens ou e-mails.
- Catálogo `Docs/error-catalog.yaml` é conferido por teste contra os códigos/status/chaves Java.

Health permanece no formato nativo Actuator. Caminhos não permitidos como
`/actuator/env` agora são bloqueados pela segurança, não expostos como endpoints.

## Rate limiting

- Login: 10 solicitações por IP/15 minutos. Cadastro: 5 por IP/hora, incluindo sucessos e erros de validação.
- `429` inclui `Retry-After`, mensagem traduzida e correlação.
- Identidade por IP da conexão; `X-Forwarded-For` não contorna o limite.
- Duas estruturas limitadas em memória, até 10.000 chaves por rota; capacidade cheia falha fechada,
  sem expulsar janelas ativas para acomodar chaves novas.
- Operação sincronizada; testes cobrem disputa entre threads, expiração da janela e capacidade.
- **Local a um único processo:** reiniciar zera contadores, e múltiplas instâncias não compartilham limite.
  Não apresentar esse mecanismo como proteção de produção distribuída.

## Interface e acessibilidade

Formulários reativos com labels explícitos, autocomplete, confirmação de senha no cadastro,
controle de visibilidade de senha, mensagens por campo, resumo de erro e bloqueio de envio duplicado.
Mensagens extensas de Material utilizam altura dinâmica para não sobrepor os próximos controles.
Links e botões têm alvos de toque de pelo menos 44 px. Há alternativa completa por teclado.
O perfil não inventa saldo ou resultados financeiros ainda não implementados.

## Validação real no navegador

Chrome headless, sem simular o provedor de autenticação ou o banco:

- Visitante em `/account` é redirecionado ao login.
- Cadastro de dois usuários fictícios, login correto/incorreto, consulta de perfil e logout.
- Token do usuário A não consulta B usando `userId` na query.
- Nenhum token em `localStorage`/`sessionStorage`; reload exige autenticar novamente.
- Confirmação explícita de que logout local não revoga um JWT copiado.
- Rate limit real retorna `429`, mesmo variando `X-Forwarded-For`.
- Com PostgreSQL parado, perfil retorna `AUTH_DATABASE_UNAVAILABLE`/`503`, liveness `200`, readiness `503`.
- Layouts 1440, 390 e 320 px e texto ampliado em 200%, sem rolagem horizontal.
- Nenhuma exceção JavaScript não tratada; senha, e-mails, chave e tokens dos testes ausentes dos logs.

Artefatos dessa inspeção ficam em `.playwright-cli/`, ignorados pelo Git e dentro de `FinMind`.
É uma inspeção local temporária, não uma suíte E2E permanente no CI.

## Resultados finais de verificação

Validação em Windows com JDK 21.0.11, Node 24.18.0 e Docker Engine 29.6.2:

| Verificação | Resultado |
|---|---|
| `backend/mvnw.cmd -B -Pintegration clean verify` | PASS — 23 testes unitários/MVC + 20 de integração, nenhum ignorado |
| `npm ci` no frontend | PASS — instalação a partir do lockfile |
| `npm run build` | PASS — build de produção, aproximadamente 351 kB iniciais |
| `npm test -- --watch=false` | PASS — 31 testes em 8 arquivos |
| `npm audit --audit-level=high` | PASS — 0 vulnerabilidades reportadas nessa execução |
| Lint de `Docs/openapi.yaml` com Redocly 2.12.0 | PASS — somente avisos de licença ainda indefinida e servidor localhost |
| `docker compose config --quiet` | PASS — configuração validada com senha fictícia no ambiente |
| `actionlint -shellcheck= .github/workflows/ci.yml` | PASS — estrutura/expressões do workflow, sem análise ShellCheck |
| Inspeção Chrome com API e PostgreSQL reais | PASS — cadastro, login, logout, isolamento, reload, limites e indisponibilidade |

**Total: 74 testes automatizados passando**, além da inspeção funcional no navegador.
Os resultados não equivalem a auditoria de segurança ou execução do workflow no GitHub.
O CI continua configurado para executar as suítes ao publicar o projeto, sem deploy automático.

Os processos e o projeto Compose usados na inspeção foram encerrados, incluindo a remoção
do volume descartável exclusivo de validação. Nenhum banco preexistente foi removido.
Fontes, contratos, documentação e artefatos locais desta entrega estão consolidados em
`D:\Estudo_Pedro\java\Projetos\FinMind\FinMind`. A organização não altera endpoints,
catálogo de erros, migrations nem credenciais. Os comandos relativos de execução permanecem iguais.

Após a movimentação, os builds e os 74 testes foram reexecutados com sucesso nessa nova raiz,
incluindo o build limpo do backend e integração PostgreSQL real. OpenAPI e Compose também
foram validados novamente. Foi confirmado que `node_modules`, `target` e os artefatos
`.playwright-cli` continuam ignorados pelo Git do destino.

## Riscos e itens fora de escopo

- Cadastro com `409` permite inferir que um e-mail existe; aceito explicitamente no contrato
  para demonstração local, não como política definitiva para usuários reais.
- Sem confirmação de e-mail, recuperação de senha, MFA, detecção de senhas vazadas,
  pepper, revogação ou rotação automática de chaves.
- Memória em vez de persistência reduz exposição, mas não impede roubo de token por XSS ativo.
- TLS, configuração de reverse proxy, CSP da aplicação publicada, secrets manager,
  limites distribuídos e auditoria adversarial são pré-requisitos de uma futura implantação pública.
- Autorização por proprietário de carteiras/transações será implementada e testada
  quando esses recursos existirem na etapa 3; não foi declarada concluída nesta entrega.
- Sem alterações em outros projetos, sem commit ou publicação automática no GitHub.
