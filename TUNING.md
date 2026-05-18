# Pool & HTTP Server Tuning

Configurações de tuning adicionadas nos `application.properties` dos módulos `dados-pessoais-base`, `dados-pessoais-java` e `dados-pessoais-kotlin`, e em `postgres/postgresql.conf` para o servidor PostgreSQL em todos os módulos.

---

## HikariCP (pool JDBC)

Aplicado em: `dados-pessoais-base` e `dados-pessoais-java/kotlin` (perfil JPA).

```properties
spring.datasource.hikari.minimum-idle=5
spring.datasource.hikari.maximum-pool-size=10   # base (Tomcat)
spring.datasource.hikari.maximum-pool-size=20   # java/kotlin (WebFlux + boundedElastic)
spring.datasource.hikari.connection-timeout=30000
spring.datasource.hikari.idle-timeout=600000
spring.datasource.hikari.max-lifetime=1800000
spring.datasource.hikari.keepalive-time=60000
```

### Por que melhora o desempenho

**`minimum-idle` / `maximum-pool-size` separados**
Sem essa separação, o HikariCP trata `minimum-idle` como igual a `maximum-pool-size` e mantém o pool sempre no tamanho máximo. Com a separação explícita, conexões ociosas são devolvidas ao banco após o `idle-timeout`, reduzindo pressão no PostgreSQL — cada conexão consome ~5–10 MB de memória no servidor.

O `maximum-pool-size` nos projetos Java/Kotlin é 20 (em vez de 10) porque o perfil JPA em WebFlux usa `Schedulers.boundedElastic()` para executar operações bloqueantes; o pool precisa suportar a concorrência desse scheduler.

**`keepalive-time=60000`**
Firewalls e load balancers em nuvem (AWS, GCP) fecham silenciosamente conexões TCP ociosas após 5–15 minutos, sem fechar o socket. O HikariCP não percebe e tenta reutilizar uma conexão morta, causando erro na primeira query. O keepalive envia um `SELECT 1` periódico pela conexão idle para mantê-la viva na visão do firewall.

**`max-lifetime=1800000` (30 min)**
Conexões antigas acumulam estado no servidor PostgreSQL (estatísticas, cursores, locks esquecidos). Reciclar cada conexão a cada 30 min garante que o pool nunca reutilize conexões velhas demais. Deve ser sempre menor que o `tcp_keepalives_idle` do PostgreSQL (padrão: 2 horas).

**`connection-timeout=30000`**
Sem isso, uma requisição que não consegue conexão do pool pode esperar indefinidamente, travando a thread/coroutine. Com 30 s de timeout, o pool falha rápido e o erro chega ao cliente em vez de acumular.

---

## Tomcat (dados-pessoais-base)

```properties
server.tomcat.threads.max=200
server.tomcat.threads.min-spare=10
server.tomcat.accept-count=100
server.tomcat.max-connections=8192
server.tomcat.connection-timeout=5s
```

### Por que melhora o desempenho

**`max-connections=8192` / `accept-count=100`**
`max-connections` é o limite de sockets TCP abertos simultaneamente. `accept-count` é a fila de conexões aguardando aceitação quando todos os workers estão ocupados. Torná-los explícitos evita surpresas ao copiar o `application.properties` para outros contextos onde os defaults do container são diferentes.

**`threads.max=200` / `threads.min-spare=10`**
Com `spring.threads.virtual.enabled=true`, o Tomcat usa um executor de virtual threads, então `threads.max` controla a fila de tarefas agendadas, não threads reais do OS. Mesmo assim, limitar a 200 evita que uma rajada de requisições lentas monopolize o executor.

**`connection-timeout=5s`**
Tempo que o servidor espera o cliente enviar a requisição HTTP após abrir o TCP. Sem isso, clientes lentos ou conexões abertas por scanners ficam presas indefinidamente, consumindo um slot de conexão.

---

## Netty (dados-pessoais-java e dados-pessoais-kotlin)

Configurado em `application.properties` (base), aplicado em todos os perfis pois o servidor HTTP é sempre Netty em aplicações WebFlux.

```properties
server.netty.connection-timeout=5s
server.netty.idle-timeout=60s
server.netty.max-keep-alive-requests=1000
```

### Por que melhora o desempenho

**`connection-timeout=5s`**
Mesmo princípio do Tomcat — libera slots de conexão de clientes que abriram o TCP mas não enviaram dados.

**`idle-timeout=60s`**
Netty mantém conexões HTTP keep-alive abertas para reutilização. Sem esse timeout, conexões podem ficar abertas indefinidamente, consumindo file descriptors do OS. 60 s é um balanço entre reutilização e liberação de recursos.

**`max-keep-alive-requests=1000`**
Limita quantas requisições uma conexão TCP pode reutilizar antes de ser fechada e reaberta. Sem isso, uma conexão muito longeva pode acumular estado interno no Netty (buffers, contadores), causando degradação gradual. Fechar e reabrir periodicamente garante que cada conexão começa limpa.

---

## R2DBC Pool (dados-pessoais-java e dados-pessoais-kotlin — perfil r2dbc)

Configurado em `application-r2dbc.properties`.

```properties
spring.r2dbc.pool.initial-size=5
spring.r2dbc.pool.max-size=20
spring.r2dbc.pool.max-idle-time=30m
spring.r2dbc.pool.max-acquire-time=10s
spring.r2dbc.pool.max-life-time=60m
spring.r2dbc.pool.validation-query=SELECT 1
```

### Por que melhora o desempenho

**`max-idle-time=30m`**
Equivalente ao `idle-timeout` do HikariCP — evita que conexões ociosas fiquem abertas indefinidamente consumindo resources no PostgreSQL.

**`max-acquire-time=10s`**
Tempo máximo que uma coroutine/Mono espera para obter uma conexão do pool. Sem isso, backpressure reativo pode acumular uma fila enorme de operações esperando conexão, com memória crescendo sem limite. Com 10 s, o operador falha rápido e emite erro ao cliente.

**`max-life-time=60m`**
Mesmo conceito do `max-lifetime` do HikariCP — recicla conexões periodicamente para evitar acúmulo de estado no servidor PostgreSQL.

**`validation-query=SELECT 1`**
Antes de entregar uma conexão ao código de aplicação, o pool executa esse query para verificar que está viva. Sem isso, conexões mortas (por restart do banco ou timeout de firewall) só falhariam dentro da query de negócio, propagando o erro ao usuário. Com a validação, o pool descarta a conexão morta e tenta outra do pool.

---

## PostgreSQL (`postgres/postgresql.conf`)

Arquivo centralizado montado em todos os `docker-compose.yml` via:

```yaml
command: postgres -c config_file=/etc/postgresql/postgresql.conf
volumes:
  - ../postgres/postgresql.conf:/etc/postgresql/postgresql.conf:ro
```

Calibrado para containers Docker com ~1–2 GB RAM e SSD/NVMe.

### Conexões

**`listen_addresses = '*'`**
Obrigatório em Docker. Sem este parâmetro o PostgreSQL escuta apenas `localhost` e rejeita conexões de outros containers (aplicação, health-check). A imagem oficial define `'*'` no arquivo gerado automaticamente na inicialização, mas ao usar `-c config_file=` nosso arquivo substitui o gerado — portanto o parâmetro precisa estar explícito aqui.

**`max_connections = 50`**
Reduzido do default de 100 para alinhar com o maior pool de conexões das aplicações (HikariCP max-pool-size = 20) mais margem para sessões administrativas. Cada conexão PostgreSQL aloca ~5–10 MB de memória no servidor independentemente de estar ativa; limitar evita desperdício de memória em conexões ociosas.

### Memória

**`shared_buffers = 256MB`**
Cache compartilhado de páginas do PostgreSQL — a principal alocação de memória. O padrão do Docker é 128 MB, claramente insuficiente. Regra geral: 25% da RAM disponível para o container. 256 MB é adequado para containers com 1–2 GB.

**`effective_cache_size = 768MB`**
Não aloca memória; é uma dica ao planejador sobre quanto cache total (shared_buffers + page cache do OS) está disponível. Com valores baixos, o planejador prefere sequential scans em vez de index scans. Regra geral: 75% da RAM.

**`work_mem = 16MB`**
Memória para cada operação de sort ou hash join. O padrão (4 MB) força o PostgreSQL a usar disco para sorts médios. Atenção: este valor multiplica por número de conexões × operações por query no pior caso, então 16 MB é seguro para OLTP com queries simples.

**`maintenance_work_mem = 128MB`**
Memória para VACUUM, CREATE INDEX e ALTER TABLE. Não multiplica por conexão (manutenção é serializada), então pode ser maior. Valores maiores aceleram reindexação e vacuum de tabelas grandes.

**`jit = off`**
Desabilita JIT compilation. Para OLTP com queries curtas e simples, o overhead de compilação JIT (10–100 ms) supera qualquer ganho de execução. JIT é benéfico apenas para queries analíticas longas (OLAP).

### WAL

**`wal_buffers = 16MB`**
Buffer de escrita do WAL em memória antes de ir ao disco. O default é 1/32 de `shared_buffers` (8 MB nesta config). 16 MB é o máximo a partir do qual não há ganho adicional.

**`checkpoint_completion_target = 0.9`**
Fracão do intervalo entre checkpoints em que as escritas sujas são distribuídas no disco. 0.9 = espalhar em 90% do tempo, suavizando picos de I/O. O padrão no PostgreSQL 17 já é 0.9, mas torná-lo explícito documenta a intenção.

**`min_wal_size = 80MB` / `max_wal_size = 1GB`**
Tamanho do WAL acumulado antes de forçar um checkpoint. Valores maiores reduzem a frequência de checkpoints (menos I/O de flushing) ao custo de um recovery mais demorado em crash. 1 GB é equilibrado para desenvolvimento.

### Planejador de queries

**`random_page_cost = 1.1`**
Custo relativo de I/O aleatório vs sequencial. O default é 4.0, calibrado para HDD. Em SSD/NVMe (ou volumes Docker no host), random I/O é quase tão rápido quanto sequencial. Com 1.1, o planejador favorece index scans em vez de sequential scans, o que é a escolha certa em SSD.

**`effective_io_concurrency = 200`**
Número de operações de I/O simultâneas que o sistema de armazenamento consegue atender. Para SSD: 200. Para HDD: 2. Afeta bitmap heap scans e prefetch.

**`default_statistics_target = 200`**
Profundidade das estatísticas coletadas por coluna para o planejador. O padrão (100) pode gerar estimativas imprecisas em colunas com alta cardinalidade. 200 melhora a qualidade dos planos de execução.

### Autovacuum

**`autovacuum_vacuum_scale_factor = 0.05`**
Fração da tabela que precisa ter tuplas mortas antes de disparar VACUUM automático. O default (0.2 = 20%) é muito conservador para tabelas pequenas: uma tabela de 1000 linhas só receberia VACUUM após 200 updates. Com 0.05 (5%), o vacuum é mais frequente, mantendo o bloat baixo e os index scans eficientes.

**`autovacuum_analyze_scale_factor = 0.025`**
Mesmo conceito para ANALYZE. 2.5% garante que as estatísticas do planejador se mantenham atualizadas mesmo em tabelas pequenas com alta taxa de modificação.

### Logging

**`log_min_duration_statement = 200`**
Loga qualquer query que demore mais de 200 ms. Essencial durante desenvolvimento para identificar queries N+1, full table scans e ausência de índices. Em produção, ajustar para 1000–5000 ms.

---

## Lógica geral

Todas as configurações seguem o mesmo padrão: **falhar rápido, liberar recursos ociosos, reciclar estado acumulado**. O default dos frameworks é tolerante por natureza — funciona em qualquer ambiente mas não é ótimo em nenhum. O tuning explícito adapta o comportamento ao contexto real da aplicação: PostgreSQL externo, carga de produção e infraestrutura com firewalls.
