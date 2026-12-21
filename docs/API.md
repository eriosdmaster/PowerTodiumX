# APIs implementadas

## EventBus

Registra listeners por tipo de evento e prioridade. Listeners `MONITOR` ainda são chamados após cancelamento; os demais são ignorados.

```java
EventBus events = new EventBus();
AutoCloseable registration = events.register(MyEvent.class, EventPriority.NORMAL, event -> System.out.println(event));
events.publish(new MyEvent());
registration.close();
```

Exceções de listeners são registradas com `System.Logger` e não interrompem os listeners seguintes.

## ServerScheduler

Tarefas síncronas ficam na fila até `runPendingSyncTasks()`. Tarefas assíncronas usam um executor de thread única agendado.

```java
try (ServerScheduler scheduler = new ServerScheduler("example-async")) {
    SyncTask sync = scheduler.scheduleSync(() -> System.out.println("tick"));
    AsyncTask async = scheduler.scheduleAsync(() -> System.out.println("async"), Duration.ofSeconds(1));
    scheduler.runPendingSyncTasks();
}
```

## Permissões

`PermissionManager` resolve permissões diretas, curingas e herança entre grupos. Grupos desconhecidos e ciclos são rejeitados.

```java
PermissionManager permissions = new PermissionManager();
permissions.register(new PermissionGroup("base", Set.of("world.edit")));
permissions.register(new PermissionGroup("builder", "base", Set.of("world.spawn")));
PermissionSubject subject = permissions.subject(Set.of("builder"), Set.of());
```

## Comandos

`CommandDispatcher` registra nomes e aliases, verifica permissões e envia erros ao `CommandSender`.

```java
CommandDispatcher dispatcher = new CommandDispatcher();
dispatcher.register(new HelpCommand(dispatcher));
dispatcher.dispatch(sender, "help");
```

## Ciclo de vida

`PowerTodiumServer` expõe `start()`, `stop()`, `getEventBus()`, `getScheduler()` e `getCommandDispatcher()`. Os eventos `Starting`, `Started`, `Stopping` e `Stopped` estão em `ServerEvents`.
