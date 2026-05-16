# Load Tests — Dados Pessoais

Plano JMeter único reutilizável para comparar o desempenho das três implementações.

## Pré-requisitos

- [Apache JMeter 5.6+](https://jmeter.apache.org/download_jmeter.cgi)
- A aplicação a ser testada deve estar **no ar** antes de rodar

## Parâmetros configuráveis

| Parâmetro | Padrão | Descrição |
|---|---|---|
| `host` | `localhost` | Host da aplicação |
| `port` | `8080` | Porta HTTP |
| `threads` | `50` | Threads concorrentes |
| `rampUpSeconds` | `60` | Tempo de ramp-up (s) |
| `durationSeconds` | `300` | Duração da carga (s) |
| `thinkTimeMs` | `1000` | Média do think time (ms) |
| `thinkTimeDeviation` | `200` | Desvio do think time (ms) |
| `setupRecords` | `20` | Registros criados no pool de setup |
| `tag` | `run` | Identificador da execução (informativo) |

O arquivo de resultados **não tem caminho padrão** — deve ser informado explicitamente para evitar
conflito de caminhos relativos entre GUI e CLI. Use `-JresultsFile=` ou `-l` conforme abaixo.

## Execução

Execute sempre a partir do diretório `load-tests/`, com a opção `-t` apontando para `load-test.jmx`.
O flag `-l` grava todos os resultados no arquivo JTL indicado (caminho absoluto ou relativo ao diretório atual).

```powershell
cd load-tests

# Kotlin — perfil JPA  (subir com: ./gradlew bootRun)
jmeter -n -t load-test.jmx -Jtag=kotlin-jpa -l results/kotlin-jpa.jtl

# Kotlin — perfil R2DBC  (subir com: ./gradlew bootRun --args='--spring.profiles.active=r2dbc')
jmeter -n -t load-test.jmx -Jtag=kotlin-r2dbc -l results/kotlin-r2dbc.jtl

# Java — perfil JPA  (subir com: ./mvnw spring-boot:run)
jmeter -n -t load-test.jmx -Jtag=java-jpa -l results/java-jpa.jtl

# Java — perfil R2DBC  (subir com: ./mvnw spring-boot:run "-Dspring-boot.run.arguments=--spring.profiles.active=r2dbc")
jmeter -n -t load-test.jmx -Jtag=java-r2dbc -l results/java-r2dbc.jtl

# Go  (subir com: make run)
jmeter -n -t load-test.jmx -Jtag=go -l results/go.jtl
```

### Ajustar carga sem editar o arquivo

```powershell
# Carga conservadora (desenvolvimento local)
jmeter -n -t load-test.jmx -Jthreads=10 -JrampUpSeconds=30 -JdurationSeconds=120 `
       -Jtag=kotlin-jpa -l results/kotlin-jpa.jtl

# Carga agressiva (máquina dedicada)
jmeter -n -t load-test.jmx -Jthreads=100 -JrampUpSeconds=60 -JdurationSeconds=600 `
       -Jtag=kotlin-jpa -l results/kotlin-jpa.jtl
```

### Salvar resultados pelo listener (alternativa ao `-l`)

Para usar o listener **Simple Data Writer** em vez do `-l`, passe o caminho absoluto via propriedade:

```powershell
jmeter -n -t load-test.jmx -Jtag=kotlin-jpa -JresultsFile=E:\projetos\...\load-tests\results\kotlin-jpa.jtl
```

## Gerar relatório HTML

```powershell
# Gerar dashboard para cada JTL  (criar a pasta de destino antes)
jmeter -g results/kotlin-jpa.jtl  -o reports/kotlin-jpa
jmeter -g results/kotlin-r2dbc.jtl -o reports/kotlin-r2dbc
jmeter -g results/java-jpa.jtl    -o reports/java-jpa
jmeter -g results/java-r2dbc.jtl  -o reports/java-r2dbc
jmeter -g results/go.jtl          -o reports/go
```

Abra `reports/<nome>/index.html` no navegador.

## Estrutura do plano

```
setUp 1 — Limpeza prévia
  Remove todos os registros com username "jmeter_*" que possam ter ficado
  de execuções anteriores (especialmente relevante para o Go/PostgreSQL).

setUp 2 — Criação do pool (${setupRecords} registros)
  Cria N pessoas via POST e salva seus IDs em pessoas_ids.csv.
  Esses IDs são usados pelas threads de leitura e atualização durante a carga.

Carga principal — 60% leitura / 40% escrita
  60% → Random entre: GET /pessoas, GET /pessoas/{id}, GET /conhecimentos
  40% → Random entre:
    PUT /pessoas/{id}        (atualiza registro do pool — pool permanece intacto)
    POST /pessoas → DELETE   (auto-suficiente: cada thread cria e deleta o seu registro)

tearDown — Limpeza final
  Remove todos os registros "jmeter_*" restantes.
```

## Notas

- O arquivo `pessoas_ids.csv` é gerado automaticamente no setUp e sobrescrito a cada execução.
- O diretório `results/` é criado automaticamente pelo setUp se não existir.
- O diretório `reports/` deve ser criado manualmente antes de gerar o dashboard.
- O think time usa distribuição Gaussiana: `delay ≈ thinkTimeMs + Gaussian(0, thinkTimeDeviation)`.
- Todos os registros criados pelo plano usam o prefixo `jmeter_` no username,
  o que permite a limpeza automática sem controle externo de IDs.
