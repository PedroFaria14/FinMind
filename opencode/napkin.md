# Guardanapo (Napkin)

## Regras de Curadoria

- Manter somente orientações recorrentes de alto valor, ordenadas por prioridade.
- Máximo de 10 itens por categoria; cada item contém data e uma ação explícita.
- Não usar como histórico de sessões.

## Execução e Validação (Prioridade Máxima)

1. **[2026-12-02] Trabalhar na raiz consolidada, não no repositório pai**
   Faça isto em vez disso: use a pasta `FinMind/FinMind`, que contém `backend/`,
   `frontend/`, `compose.yaml` e o remote `origin`; preserve o `.git` externo sem usá-lo para versionar este código.

2. **[2026-12-01] Integração requer PostgreSQL real e Docker Engine**
   Faça isto em vez disso: execute `backend/mvnw -Pintegration verify` com Docker ativo;
   não substitua PostgreSQL por H2 nem relate o `verify` padrão como teste de integração.

3. **[2026-12-02] Chave JWT obrigatória, distinta dos testes**
   Faça isto em vez disso: exporte `JWT_SECRET_BASE64` com pelo menos 32 bytes aleatórios
   antes de iniciar a JVM; nos testes use chaves efêmeras, nunca um segredo padrão no código.

## Confiabilidade de Shell e Comandos

1. **[2026-12-01] Propriedades Maven no PowerShell**
   Faça isto em vez disso: coloque argumentos `-Dnome=valor` entre aspas, principalmente
   quando o valor contiver pontos, evitando divisão indevida dos argumentos.

## Regras de Comportamento do Domínio

1. **[2026-12-01] IA não autoriza escrita financeira**
   Faça isto em vez disso: preserve propostas com confirmação explícita autenticada;
   REST e ferramentas de IA devem compartilhar os mesmos casos de uso.

2. **[2026-12-02] Cadastro concorrente sem registrar e-mail em exceção SQL**
   Faça isto em vez disso: preserve a constraint única e o insert atômico com `ON CONFLICT`;
   não substitua isso por uma consulta prévia seguida de insert desprotegido.

3. **[2026-12-02] Dinheiro exato no caminho inteiro**
   Faça isto em vez disso: preserve BigDecimal/NUMERIC(19,2) e strings decimais na API/UI;
   não use float, double, Number ou parseFloat para calcular ou formatar valores monetários.

4. **[2026-12-02] Idempotência e saldo pertencem à mesma transação**
   Faça isto em vez disso: preserve reserva única por usuário/chave, lock da carteira e commit
   conjunto de saldo/entrada/reserva; não grave a chave ou altere saldo em outra conexão/transação.

5. **[2026-12-02] SDK pode logar prompts em respostas inválidas**
   Faça isto em vez disso: mantenha `org.springframework.ai` em OFF, handler externo sanitizado
   e métricas/logs próprios sem texto; teste respostas malformadas antes de ativar um provider real.

6. **[2026-12-02] Testes do assistente não podem gerar cobrança**
   Faça isto em vez disso: force MOCK nos testes Spring/inspeções e use HTTP in-process no SDK;
   trate o teste real OpenAI como operação separada, autorizada e com dados fictícios.
