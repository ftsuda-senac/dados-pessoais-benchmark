# Melhorias no Teste de Carga — JMeter

Melhorias identificadas para o plano `load-test.jmx` com o objetivo de ressaltar diferenças reais entre as stacks avaliadas.

**Status geral:** 5 / 8 concluídas  
**Arquivo com implementações:** `load-test-v2.jmx`

---

## Legenda

| Símbolo | Significado |
|---|---|
| `[ ]` | Pendente |
| `[x]` | Concluída |
| `[-]` | Descartada / não aplicável |

**Impacto:** Alto / Médio / Baixo — diferença esperada nos resultados comparativos  
**Esforço:** Trivial (< 5 min) / Baixo (< 30 min) / Médio (< 2 h)

---

## T1 — Cenário de saturação sem think time

**Status:** `[x]` — implementado em `load-test-v2.jmx` como ThreadGroup `"Saturação — sem think time [T1]"` (enabled=false por padrão)  
**Impacto:** Alto | **Esforço:** Baixo  
**Arquivo afetado:** `load-test.jmx`

### Problema

Com `thinkTimeMs=500`, o teto teórico é `threads / think_time ≈ 200 RPS` independente da stack. Todas as stacks ficaram entre 140–167 RPS — o gargalo é o think time, não o servidor. As diferenças entre stacks são comprimidas pela mesma constante:

```
RPS esperado = threads / (think_time + avg_response)
Go original (161 ms avg):  100 / (0.500 + 0.161) = 151 RPS  →  obteve 140
Java Base   ( 44 ms avg):  100 / (0.500 + 0.044) = 184 RPS  →  obteve 167
```

Sem think time, um servidor com 4 ms de latência entrega ~25× mais RPS que um com 161 ms — diferença que o teste atual achata para ~1,2×.

### O que fazer

Adicionar um segundo `ThreadGroup` no mesmo `.jmx` (desabilitado por padrão, ativável via propriedade):

- `threads = 50`
- `rampUpSeconds = 10`
- `durationSeconds = 60`
- **sem GaussianRandomTimer** (ou com `delay = 0`)
- mesma lógica de amostragem (60% leitura / 40% escrita)
- `ResultCollector` separado com arquivo `${__P(outputFile,results-saturation.jtl)}`

Isso revela o throughput máximo real (ponto de saturação) de cada stack.

---

## T2 — Separar janela de medição do ramp-up

**Status:** `[x]` — implementado em `load-test-v2.jmx` via Opção B: `durationSeconds` default alterado para 240 (60 s ramp + 180 s steady state). Filtrar `timeStamp > rampUpSeconds*1000` no JTL para análise somente do regime estacionário.  
**Impacto:** Alto | **Esforço:** Baixo  
**Arquivo afetado:** `load-test.jmx`

### Problema

O `ResultCollector` grava desde `t=0`, incluindo os 60 s de ramp-up onde nem todas as threads estão ativas. O JVM aproveita o ramp-up para JIT warmup (carga menor, cache aquece sem pressão total); o GraalVM native começa no pico imediatamente. Incluir o ramp-up na medição beneficia artificialmente o JVM comparado ao native.

Com 60 s de ramp-up em 180 s de duração, ~33% do teste está em regime transitório.

### O que fazer

Duas abordagens possíveis (escolher uma ao implementar):

**Opção A — `starttime` no ResultCollector:** configurar `ResultCollector.start_time` para `rampUpSeconds * 1000 ms` após o início, de forma que apenas o regime estacionário seja gravado no JTL.

**Opção B — Delay no ThreadGroup + duração estendida:** manter `rampUpSeconds=60` mas aumentar `durationSeconds` para `60 + 180 = 240` e anotar nos resultados que os primeiros 60 s são descartados. O JTL tem `timeStamp` para filtrar na análise.

A opção B é mais simples de implementar sem alterar a estrutura do JMX.

---

## T3 — Corrigir artefato de CSV do TransactionController

**Status:** `[x]` — implementado em `load-test-v2.jmx`: `TransactionController.parent=false` em ambos os grupos (principal e saturação).  
**Impacto:** Baixo (qualidade dos dados) | **Esforço:** Trivial  
**Arquivo afetado:** `load-test.jmx`

### Problema

O `TransactionController "POST → DELETE"` tem `parent=true`, o que faz o JMeter emitir uma linha de summary no JTL com `responseMessage` contendo vírgula:

```
Number of samples in transaction: 2, number of failing samples: 0
```

Parsers que não tratam RFC 4180 (campos entre aspas) interpretam essa vírgula como separador de coluna e corrompem a linha, produzindo ~8% de erros falsos. O campo `success=false` na linha corrompida contamina métricas de taxa de erro.

### O que fazer

Alterar `TransactionController.parent` de `true` para `false`:

```xml
<boolProp name="TransactionController.parent">false</boolProp>
```

Com `parent=false`, o JMeter emite apenas as duas sub-amostras (`POST /pessoas (load)` e `DELETE /pessoas/{tmp_id}`) individualmente, sem linha de summary. O CSV fica limpo e o falso-positivo desaparece.

---

## T4 — Parametrizar arquivo de saída do ResultCollector

**Status:** `[x]` — implementado em `load-test-v2.jmx`: `filename=${outputFile}` (default `results.jtl`) e `filename=${satOutputFile}` (default `results-saturation.jtl`). Passar via `-JoutputFile=results-go-v2.jtl`.  
**Impacto:** Baixo (portabilidade) | **Esforço:** Trivial  
**Arquivo afetado:** `load-test.jmx`

### Problema

O `filename` do `ResultCollector` está hardcoded com caminho absoluto da máquina de desenvolvimento:

```xml
<stringProp name="filename">E:\projetos\spring-boot-4-reactive-r2dbc-native\load-tests\results.jtl</stringProp>
```

Em qualquer outra máquina ou ambiente CI/CD o arquivo é gravado no caminho errado ou o teste falha silenciosamente.

### O que fazer

Substituir pelo uso da variável JMeter `__P` com default relativo:

```xml
<stringProp name="filename">${__P(outputFile,results.jtl)}</stringProp>
```

Uso via linha de comando:

```powershell
jmeter -n -t load-test.jmx -JoutputFile=results-go-v2.jtl
```

---

## T5 — Dataset fixo e estável para GET /pessoas

**Status:** `[ ]`  
**Impacto:** Médio | **Esforço:** Baixo  
**Arquivo afetado:** `load-test.jmx`

### Problema

Durante o teste, `POST /pessoas (load)` cria registros temporários que ficam visíveis em `GET /pessoas` antes do `DELETE /pessoas/{tmp_id}` correspondente. O tamanho do payload de `GET /pessoas` varia ao longo do teste — tornando comparações entre instantes do teste inconsistentes. Além disso, o `CSVDataSet` com `recycle=true` pode distribuir IDs do pool para threads que ainda não foram criados (race condition entre setup e carga).

### O que fazer

- Separar o pool de leitura (IDs do setUp) do ciclo de escrita (POST→DELETE). O `CSVDataSet` `pessoas_ids.csv` deve conter **apenas** os IDs criados no `setUp 2` e nunca ser modificado durante a carga.
- O ciclo `POST → DELETE` no grupo de escrita usa `tmp_id` extraído da resposta — não lê do CSV. Esse fluxo já está correto; basta garantir que os registros transientes **não** sejam adicionados ao `pessoas_ids.csv`.
- Remover qualquer append ao `pessoas_ids.csv` que ocorra fora do `setUp 2`.

---

## T6 — Testar com dataset maior (setupRecords = 500 e 1000)

**Status:** `[ ]`  
**Impacto:** Alto | **Esforço:** Baixo  
**Arquivo afetado:** `load-test.jmx` (parâmetro), scripts de execução

### Problema

Com `setupRecords=100`, `GET /pessoas` retorna ~25 KB. A diferença entre "1 query LEFT JOIN" e "N+1 queries" é visível mas não dramática. Com 500 ou 1000 registros:

- Stacks com N+1 (R2DBC original): `N` queries × `M` conhecimentos — colapso proporcional ao dataset
- Stacks com JOIN único (R2DBC refatorado, Go v2): latência cresce linearmente com o volume de resposta, não com o número de queries

Esse cenário também revelaria a diferença entre serialização JSON do Netty (WebFlux) e do Tomcat (MVC) para payloads grandes.

### O que fazer

- `setupRecords` já é um parâmetro (`${__P(setupRecords,100)}`); não requer alteração no JMX.
- Executar o teste com `-JsetupRecords=100`, `-JsetupRecords=500` e `-JsetupRecords=1000` para cada stack.
- Criar nomes de arquivo de saída distintos por combinação: `results-{stack}-{dataset}.jtl`.
- Atualizar `ANALISE-RESULTADOS-POSTGRESQL.md` com os resultados em tabela separada.

---

## T7 — Substituir RandomController por distribuição ponderada

**Status:** `[x]` — implementado em `load-test-v2.jmx`: `RandomController` e `ThroughputController` 60%/40% substituídos por 5 `ThroughputController` diretos no ThreadGroup (35/25/15/15/10%). Sem necessidade de plugin.  
**Impacto:** Médio | **Esforço:** Médio  
**Arquivo afetado:** `load-test.jmx`

### Problema

O `RandomController` distribui uniformemente entre os endpoints filhos. `GET /conhecimentos` (5 registros, sub-ms) e `GET /pessoas` (JOIN completo, dezenas de ms) têm o mesmo peso dentro do bloco de leitura. Isso dilui o impacto dos endpoints que mais diferenciam as stacks.

Distribuição atual (implícita):
- `GET /pessoas` — 1/3 das leituras (~20% do total)
- `GET /pessoas/{id}` — 1/3 das leituras (~20% do total)
- `GET /conhecimentos` — 1/3 das leituras (~20% do total)
- `PUT /pessoas/{id}` — 1/2 das escritas (~20% do total)
- `POST → DELETE` — 1/2 das escritas (~20% do total)

### O que fazer

Substituir o `RandomController` pelo plugin **Weighted Switch Controller** (requer `jmeter-plugins-casutg`) com os seguintes pesos:

| Endpoint | Peso sugerido | Justificativa |
|---|---|---|
| `GET /pessoas/{id}` | 35% | Operação mais comum; diferencia JOIN vs N+1 por ID |
| `GET /pessoas` | 15% | Estresse do JOIN completo; diferencia serialização |
| `GET /conhecimentos` | 10% | Leitura trivial; baseline de overhead HTTP |
| `PUT /pessoas/{id}` | 25% | Operação de escrita com associação; diferencia UPDATE strategy |
| `POST → DELETE` | 15% | Ciclo completo; estresse de INSERT + uniqueness checks |

Alternativa sem plugin: usar `ThroughputController` aninhados com percentuais explícitos dentro do bloco de leitura.

---

## T8 — Carga em degraus (step load)

**Status:** `[ ]`  
**Impacto:** Alto | **Esforço:** Médio  
**Arquivo afetado:** `load-test.jmx`

### Problema

Com um único nível de 100 threads, não é possível identificar em qual nível de concorrência cada stack começa a degradar (latência cresce abruptamente) nem qual o throughput máximo antes de saturar o pool de conexões. A progressão JVM vs native e bloqueante vs reativo pode ter comportamentos muito diferentes sob alta concorrência.

### O que fazer

Adicionar um `ThreadGroup` separado usando o plugin **Ultimate Thread Group** (ou `jp@gc - Stepping Thread Group`) com a seguinte progressão:

| Fase | Threads | Duração | Objetivo |
|---|---|---|---|
| Aquecimento | 10 | 30 s | Estabilizar JIT / conexões |
| Degrau 1 | 25 | 60 s | Regime leve |
| Degrau 2 | 50 | 60 s | Regime médio |
| Degrau 3 | 100 | 60 s | Regime atual |
| Degrau 4 | 150 | 60 s | Regime elevado |
| Degrau 5 | 200 | 60 s | Busca de saturação |
| Resfriamento | 10 | 30 s | Verificar recuperação |

Cada degrau deve ter RPS, P50, P90 e P99 medidos separadamente (filtrar por intervalo de `timeStamp` no JTL). O ponto onde P99 cruza 1 s ou onde RPS para de crescer indica a saturação de cada stack.

---

## Ordem de implementação sugerida

Implementar nesta sequência para maximizar o retorno por esforço:

1. **T3** — Trivial, elimina dado contaminado imediatamente
2. **T4** — Trivial, portabilidade
3. **T1** — Baixo esforço, maior impacto na diferenciação
4. **T2** — Baixo esforço, torna comparação JVM vs native mais justa
5. **T5** — Baixo esforço, dados mais reproduzíveis
6. **T6** — Sem alteração no JMX, apenas novos runs
7. **T7** — Médio esforço, depende de plugin
8. **T8** — Médio esforço, depende de plugin, mais revelador depois de T1–T6

---

## Dependências de plugins JMeter

| Tarefa | Plugin necessário | Instalação |
|---|---|---|
| T7 | `jmeter-plugins-casutg` (Weighted Switch Controller) | JMeter Plugins Manager → instalar `Custom Thread Groups` |
| T8 | `jmeter-plugins-casutg` (Ultimate Thread Group) | Mesmo pacote acima |

T1–T6 não requerem plugins além do JMeter padrão (5.6.x).
