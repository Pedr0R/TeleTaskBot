# TeleTaskBot

Bot de gerenciamento de rotinas e tarefas recorrentes integrado com o Telegram e construído com Spring Boot e PostgreSQL.

## 📋 Como Executar o Projeto

Para executar o projeto localmente, escolha uma das duas abordagens abaixo. Certifique-se de criar o arquivo `.env` na raiz do projeto (baseando-se no `.env.example`) e preencher o token do bot antes de começar.

### 🐳 Modo A: Rodar Tudo no Docker (Bot + Banco de Dados)
Se você quer rodar a aplicação e o banco juntos em containers Docker de forma isolada:
1. Abra o terminal na raiz do projeto.
2. Execute o comando:
   ```bash
   docker compose up --build
   ```
   *O Docker Compose lerá o `.env` automaticamente, subirá o PostgreSQL, aguardará ele estar saudável, compilará o código-fonte e iniciará o bot.*

### 💻 Modo B: Rodar apenas o Banco de Dados no Docker (E a aplicação na IDE/Terminal)
Se você deseja rodar e debugar a aplicação pela sua IDE (IntelliJ, VS Code, etc.) ou terminal, usando o banco de dados PostgreSQL do Docker:
1. Suba apenas o container do banco de dados em background:
   ```bash
   docker compose up db -d
   ```
2. Inicie a aplicação Spring Boot pela sua IDE ou executando no terminal:
   ```powershell
   .\mvnw.cmd spring-boot:run
   ```
   *A aplicação se conectará automaticamente ao PostgreSQL do Docker mapeado em `localhost:5432`.*

---

## 📌 ToDo (Lista de Tarefas)
- [ ] Criar interface para adicionar/importar tasks
- [ ] Lembretes de rotina (ex: como está o seu dia? Conseguiu fazer as tarefas x,y,z?)

