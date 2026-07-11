# Guia de Migração para Banco de Dados (Spring Data JPA)

Este guia orienta o processo de migração do armazenamento em JSON (`routine.json`) para um banco de dados relacional usando **Spring Data JPA** e **H2 Database** (para desenvolvimento local) ou **PostgreSQL** (para produção).

---

## Passo 1: Atualizar Dependências (`pom.xml`)

Substitua as dependências não padrão de JPA/Web no seu [pom.xml](file:///C:/Users/Pedro/Desktop/Projetos_pessoais/TeleTaskBot/pom.xml) pelas seguintes:

```xml
	<dependencies>
		<!-- Spring Boot Web Starter (contém o Tomcat e MVC básico) -->
		<dependency>
			<groupId>org.springframework.boot</groupId>
			<artifactId>spring-boot-starter-web</artifactId>
		</dependency>

		<!-- Spring Data JPA (JPA + Hibernate) -->
		<dependency>
			<groupId>org.springframework.boot</groupId>
			<artifactId>spring-boot-starter-data-jpa</artifactId>
		</dependency>

		<!-- H2 Database (Banco de dados em memória/arquivo ideal para desenvolvimento local rápido) -->
		<dependency>
			<groupId>com.h2database</groupId>
			<artifactId>h2</artifactId>
			<scope>runtime</scope>
		</dependency>

		<!-- Opcional: Driver PostgreSQL (se for rodar o banco persistente no Docker ou nuvem) -->
		<!--
		<dependency>
			<groupId>org.postgresql</groupId>
			<artifactId>postgresql</artifactId>
			<scope>runtime</scope>
		</dependency>
		-->

		<!-- Telegram Bot Starters -->
		<dependency>
			<groupId>org.telegram</groupId>
			<artifactId>telegrambots-springboot-longpolling-starter</artifactId>
			<version>10.0.0</version>
		</dependency>
		<dependency>
			<groupId>org.telegram</groupId>
			<artifactId>telegrambots-client</artifactId>
			<version>10.0.0</version>
		</dependency>

		<!-- Spring Boot Test Starter (padrão) -->
		<dependency>
			<groupId>org.springframework.boot</groupId>
			<artifactId>spring-boot-starter-test</artifactId>
			<scope>test</scope>
		</dependency>
	</dependencies>
```

---

## Passo 2: Configurar o Banco em `application.properties`

Adicione as configurações abaixo no arquivo [application.properties](file:///C:/Users/Pedro/Desktop/Projetos_pessoais/TeleTaskBot/src/main/resources/application.properties):

### Opção A: Banco H2 (Grava localmente em arquivo dentro do projeto)
```properties
spring.application.name=TeleTaskBot
server.port=${PORT:8080}

# H2 Database Config
spring.datasource.url=jdbc:h2:file:./data/teletaskdb;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE
spring.datasource.driverClassName=org.h2.Driver
spring.datasource.username=sa
spring.datasource.password=
spring.h2.console.enabled=true
spring.h2.console.path=/h2-console

# Hibernate / JPA Config
spring.jpa.database-platform=org.hibernate.dialect.H2Dialect
spring.jpa.hibernate.ddl-auto=update
spring.jpa.show-sql=true
spring.jpa.properties.hibernate.format_sql=true
```

### Opção B: Banco PostgreSQL (Se estiver rodando banco externo)
```properties
# PostgreSQL Database Config
spring.datasource.url=jdbc:postgresql://localhost:5432/teletaskdb
spring.datasource.username=postgres
spring.datasource.password=sua_senha
spring.datasource.driverClassName=org.postgresql.Driver

# Hibernate / JPA Config
spring.jpa.database-platform=org.hibernate.dialect.PostgreSQLDialect
spring.jpa.hibernate.ddl-auto=update
spring.jpa.show-sql=true
```

---

## Passo 3: Ajustar os Models

Atualmente, `UserModel` está anotado como entidade, mas `TaskModel` e `EventModel` não estão completamente definidos para JPA. Eles precisam de `@Entity`, `@Id`, `@GeneratedValue` e mapeamentos corretos.

### 1. Corrigir o [TaskModel.java](file:///C:/Users/Pedro/Desktop/Projetos_pessoais/TeleTaskBot/src/main/java/pedro/TeleTaskBot/model/TaskModel.java)
```java
package pedro.TeleTaskBot.model;

import jakarta.persistence.*;

@Entity
@Table(name = "tb_tasks")
public class TaskModel {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String time;
    private String description;

    @ManyToOne
    @JoinColumn(name = "user_id")
    private UserModel user;

    public TaskModel() {
    }

    public TaskModel(String time, String description) {
        this.time = time;
        this.description = description;
    }

    // Getters e Setters para id, time, description e user...
}
```

### 2. Corrigir o [EventModel.java](file:///C:/Users/Pedro/Desktop/Projetos_pessoais/TeleTaskBot/src/main/java/pedro/TeleTaskBot/model/EventModel.java)
```java
package pedro.TeleTaskBot.model;

import jakarta.persistence.*;

@Entity
@Table(name = "tb_events")
public class EventModel {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String date; // Formato yyyy-MM-dd
    private String time; // Formato HH:mm
    private String description;

    @ManyToOne
    @JoinColumn(name = "user_id")
    private UserModel user;

    public EventModel() {
    }

    public EventModel(String date, String time, String description) {
        this.date = date;
        this.time = time;
        this.description = description;
    }

    // Getters e Setters para id, date, time, description e user...
}
```

---

## Passo 4: Criar a Camada de Repositories

Crie um novo pacote `pedro.TeleTaskBot.repository` e adicione as interfaces de acesso a dados:

### 1. `UserRepository.java`
```java
package pedro.TeleTaskBot.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import pedro.TeleTaskBot.model.UserModel;
import java.util.Optional;

@Repository
public interface UserRepository extends JpaRepository<UserModel, Long> {
    Optional<UserModel> findByChatId(String chatId);
}
```

### 2. `TaskRepository.java`
```java
package pedro.TeleTaskBot.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import pedro.TeleTaskBot.model.TaskModel;

@Repository
public interface TaskRepository extends JpaRepository<TaskModel, Long> {
}
```

### 3. `EventRepository.java`
```java
package pedro.TeleTaskBot.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import pedro.TeleTaskBot.model.EventModel;

@Repository
public interface EventRepository extends JpaRepository<EventModel, Long> {
}
```

---

## Passo 5: Adaptar o `RoutineService` para usar o Banco de Dados

Substitua a lógica de manipulação do JSON no seu [RoutineService.java](file:///C:/Users/Pedro/Desktop/Projetos_pessoais/TeleTaskBot/src/main/java/pedro/TeleTaskBot/service/RoutineService.java) por chamadas de repositório.

Exemplo de estrutura atualizada para banco multiusuário:

```java
package pedro.TeleTaskBot.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pedro.TeleTaskBot.model.EventModel;
import pedro.TeleTaskBot.model.TaskModel;
import pedro.TeleTaskBot.model.UserModel;
import pedro.TeleTaskBot.repository.EventRepository;
import pedro.TeleTaskBot.repository.TaskRepository;
import pedro.TeleTaskBot.repository.UserRepository;

import java.util.List;
import java.util.Optional;

@Service
public class RoutineService {

    private final UserRepository userRepository;
    private final TaskRepository taskRepository;
    private final EventRepository eventRepository;

    public RoutineService(UserRepository userRepository, TaskRepository taskRepository, EventRepository eventRepository) {
        this.userRepository = userRepository;
        this.taskRepository = taskRepository;
        this.eventRepository = eventRepository;
    }

    // Busca ou cria o usuário pelo Chat ID do Telegram
    @Transactional
    public UserModel getOrCreateUser(String chatId, String username) {
        return userRepository.findByChatId(chatId)
                .orElseGet(() -> {
                    UserModel newUser = new UserModel();
                    newUser.setChatId(chatId);
                    newUser.setNome(username != null ? username : "User");
                    return userRepository.save(newUser);
                });
    }

    @Transactional
    public void addWeeklyTask(String chatId, String time, String description) {
        UserModel user = getOrCreateUser(chatId, null);
        TaskModel task = new TaskModel(time, description);
        task.setUser(user);
        taskRepository.save(task);
    }

    // Adicione os métodos restantes (remover tarefas, listar, etc.)
}
```

Ao adotar essa estrutura, cada usuário que interagir com o bot terá sua rotina e tarefas salvas em tabelas relacionais associadas ao seu respectivo `user_id`.
