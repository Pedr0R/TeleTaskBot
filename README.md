# TeleTaskBot

TeleTaskBot é um bot de Telegram para gerenciamento de rotinas semanais, compromissos com data definida e acompanhamento de produtividade. A aplicação roda localmente com Java 21, Spring Boot e SQLite, sem depender de Docker, PostgreSQL ou hospedagem externa.

O projeto está em evolução para uma arquitetura local unificada. O backend gerencia as tarefas e o histórico de execução no SQLite, enquanto um Agente de Produtividade dedicado lê esse banco e responde pedidos em linguagem natural pelo Telegram.

## Arquitetura

O sistema separa comandos rápidos no backend de consultas complexas no agente local.

```mermaid
flowchart LR
    Telegram["Telegram"] <--> Backend["Backend local Spring Boot"]
    Backend -->|Leitura e escrita| SQLite["SQLite em modo WAL"]
    Backend <-->|CLI assíncrono| Agent["Agente de Produtividade"]
    Agent -->|Somente leitura| SQLite
    Agent -->|API local autenticada| Backend
    Agent <-->|Regras e memória| Brain["Pasta do cérebro"]
```

Os componentes seguem cinco regras de desenho:

- O backend em Spring Boot conecta ao Telegram por Long Polling e é o único processo com permissão de escrita em `teletaskbot.db`.
- O SQLite roda em modo WAL com `busy_timeout` de 5000 milissegundos e pool HikariCP de tamanho 1 para evitar erros de bloqueio em leituras concorrentes.
- O Agente de Produtividade roda pela CLI `agy.exe` do Google Antigravity em uma sessão dedicada, com regras e arquivos Markdown de memória salvos na pasta do cérebro.
- O agente lê o banco SQLite diretamente em modo somente leitura e envia alterações de tarefas apenas para endpoints internos em `127.0.0.1` protegidos por `X-Local-Agent-Token` e `Idempotency-Key`.
- Comandos com barra executam no backend em milissegundos, enquanto mensagens em texto livre seguem de forma assíncrona para o agente.

## Stack

- Java 21
- Spring Boot 4.1.0 com Spring Web e Spring Data JPA
- SQLite com driver `sqlite-jdbc` 3.47.0.0 e dialeto `hibernate-community-dialects`
- TelegramBots 10.0.0 com Long Polling e cliente OkHttp
- Google Antigravity CLI `agy.exe`, previsto a partir da issue #7

## Como executar localmente

Você precisa ter o Java 21 instalado e um token de bot gerado pelo `@BotFather` no Telegram.

1. Crie o arquivo `.env` na raiz do repositório copiando `.env.example`.
2. Preencha a variável `TELEGRAM_BOT_TOKEN` no arquivo `.env`.
3. Inicie a aplicação pelo terminal na raiz do projeto.

No Windows:

```powershell
.\mvnw.cmd spring-boot:run
```

No Linux ou macOS:

```bash
./mvnw spring-boot:run
```

O Spring Boot importa o `.env` automaticamente e cria o arquivo `teletaskbot.db` na raiz do projeto com `journal_mode=WAL`, `busy_timeout=5000`, `synchronous=NORMAL` e `foreign_keys=ON`.

Para rodar a suíte de testes, que inclui o teste de concorrência em modo WAL:

```powershell
.\mvnw.cmd test
```

Os arquivos `Dockerfile` e `docker-compose.yml` permanecem no repositório como resquício da versão anterior com PostgreSQL e não são necessários para rodar a aplicação.

## Comandos disponíveis

Estes comandos já estão implementados no `TaskBot`:

| Comando | Ação |
| --- | --- |
| `/start`, `/help`, `/ajuda` | Exibe a lista de comandos do bot. |
| `/hoje`, `/today` | Mostra as tarefas da rotina e os compromissos de hoje. |
| `/rotina`, `/routine` | Lista toda a rotina semanal recorrente. |
| `/agenda`, `/schedule` | Lista os compromissos agendados em datas específicas. |
| `/addrotina <dia> <HH:MM> <tarefa>` | Adiciona uma tarefa semanal recorrente. Exemplo: `/addrotina segunda 08:30 Academia`. |
| `/addagenda <AAAA-MM-DD> <HH:MM> <tarefa>` | Adiciona um compromisso em uma data específica. Exemplo: `/addagenda 2026-07-12 15:00 Dentista`. |
| `/delrotina <id>` | Remove uma tarefa semanal pelo identificador. |
| `/delagenda <id>` | Remove um compromisso agendado pelo identificador. |

## Roadmap

O desenvolvimento está dividido em 9 etapas rastreadas nas issues do repositório:

| Etapa | Issue | Status | Escopo |
| --- | --- | --- | --- |
| 1/9 | #4 | Concluída | Migração da persistência de PostgreSQL para SQLite local em modo WAL com escritor único e Java 21. |
| 2/9 | #5 | Em aberto | Controle de acesso em `tb_users` com papéis `MASTER` e `USER`, aprovação via Telegram, isolamento multiusuário e troca de logs para SLF4J. |
| 3/9 | #6 | Em aberto | Histórico de eventos em `task_event_history`, comandos `/done`, `/skip` e `/historico`, e relatório matinal agendado no Spring com catch-up idempotente. |
| 4/9 | #7 | Em aberto | Pasta do cérebro do Agente de Produtividade com `INSTRUCTIONS.md`, arquivos Markdown de memória e propriedades `agent.*`. |
| 5/9 | #8 | Em aberto | Ponte assíncrona entre o backend e `agy.exe` com timeout, lock de sessão e roteamento híbrido entre comandos e texto livre. |
| 6/9 | #9 | Em aberto | API interna em `127.0.0.1` sob `/api/internal/...` com autenticação por `X-Local-Agent-Token` e deduplicação por `Idempotency-Key`. |
| 7/9 | #10 | Em aberto | Monitoramento somente leitura de sessões do Antigravity com `/agentes` e `/detalhes`, além de botões inline no Telegram. |
| 8/9 | #11 | Em aberto | Sistema híbrido de jobs com lembretes determinísticos no backend, prompts agendados no agente e gerenciamento por `/jobs`. |
| 9/9 | #12 | Em aberto | Inicialização automática no Windows, backup diário do SQLite com `VACUUM INTO` e rotação de sessão pelo comando `/resetagente`. |
