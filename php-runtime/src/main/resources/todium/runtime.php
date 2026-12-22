<?php
declare(strict_types=1);

namespace todium {
    interface Plugin {
        public function onEnable(): void;
        public function onDisable(): void;
    }

    class PluginBase implements Plugin {
        protected Server $server;
        protected string $name;

        public function initialize(Server $server, string $name): void {
            $this->server = $server;
            $this->name = $name;
            $server->setOwner($name);
        }

        public function getServer(): Server {
            $this->server->setOwner($this->name);
            return $this->server;
        }

        public function getName(): string {
            return $this->name;
        }

        public function onEnable(): void {
        }

        public function onDisable(): void {
        }
    }

    class CommandSender {
        public function __construct(private string $name) {
        }

        public function getName(): string {
            return $this->name;
        }

        public function sendMessage(string $message): void {
            \java_call('sender.message', ['sender' => $this->name, 'message' => $message]);
        }

        public function hasPermission(string $permission): bool {
            return (bool) \java_call('sender.permission', ['sender' => $this->name, 'permission' => $permission]);
        }
    }

    class Logger {
        public function info(string $message): void {
            \java_call('logger.log', ['level' => 'INFO', 'message' => $message]);
        }

        public function warning(string $message): void {
            \java_call('logger.log', ['level' => 'WARNING', 'message' => $message]);
        }

        public function error(string $message): void {
            \java_call('logger.log', ['level' => 'ERROR', 'message' => $message]);
        }
    }

    class Server {
        private string $owner = 'server';
        private Logger $logger;

        public function __construct() {
            $this->logger = new Logger();
        }

        public function setOwner(string $owner): void {
            $this->owner = $owner;
        }

        public function getName(): string {
            return 'PowerTodiumX';
        }

        public function getLogger(): Logger {
            return $this->logger;
        }

        public function getPlayers(): array {
            return \java_call('players.list', [])['players'];
        }

        public function getPlayer(string $name): ?array {
            $result = \java_call('players.get', ['name' => $name]);
            return $result['player'];
        }

        public function getWorlds(): array {
            return \java_call('worlds.list', [])['worlds'];
        }

        public function getWorld(string $name): ?array {
            $result = \java_call('worlds.get', ['name' => $name]);
            return $result['world'];
        }

        public function getConfig(string $key): ?string {
            return \java_call('storage.get', ['key' => $key])['value'];
        }

        public function setConfig(string $key, string $value): void {
            \java_call('storage.put', ['key' => $key, 'value' => $value]);
        }

        public function removeConfig(string $key): bool {
            return (bool) \java_call('storage.remove', ['key' => $key])['removed'];
        }

        public function registerCommand(string $name, callable $handler, array $aliases = [], ?string $permission = null): string {
            $callback = \todium_callback($handler, $this->owner);
            \java_call('commands.register', [
                'owner' => $this->owner,
                'name' => $name,
                'aliases' => $aliases,
                'permission' => $permission,
                'callback' => $callback,
            ]);
            return $callback;
        }

        public function on(string $event, callable $handler): string {
            $callback = \todium_callback($handler, $this->owner);
            \todium_listen($event, $callback, $this->owner);
            \java_call('events.listen', [
                'owner' => $this->owner,
                'event' => $event,
                'callback' => $callback,
            ]);
            return $callback;
        }

        public function schedule(int $delayTicks, callable $handler): string {
            if ($delayTicks < 0) {
                throw new \InvalidArgumentException('delayTicks must not be negative');
            }
            $callback = \todium_callback($handler, $this->owner);
            \java_call('scheduler.schedule', [
                'owner' => $this->owner,
                'callback' => $callback,
                'delayTicks' => $delayTicks,
            ]);
            return $callback;
        }

        public function registerScoreboardObjective(string $name, string $displayName, string $criteria = 'dummy', string $sortOrder = 'descending'): void {
            \java_call('scoreboard.objective.register', [
                'owner' => $this->owner,
                'name' => $name,
                'displayName' => $displayName,
                'criteria' => $criteria,
                'sortOrder' => $sortOrder,
            ]);
        }

        public function unregisterScoreboardObjective(string $name): bool {
            $result = \java_call('scoreboard.objective.unregister', [
                'owner' => $this->owner,
                'objective' => $name,
            ]);
            return (bool) $result['removed'];
        }

        public function getScoreboardObjectives(): array {
            return \java_call('scoreboard.objectives.list', [])['objectives'];
        }

        public function setScore(string $scoreHolder, string $objective, int $score): void {
            \java_call('scoreboard.scores.set', [
                'scoreHolder' => $scoreHolder,
                'objective' => $objective,
                'score' => $score,
            ]);
        }

        public function getScore(string $scoreHolder, string $objective): ?int {
            return \java_call('scoreboard.scores.get', [
                'scoreHolder' => $scoreHolder,
                'objective' => $objective,
            ])['score'];
        }

        public function removeScore(string $scoreHolder, string $objective): bool {
            $result = \java_call('scoreboard.scores.remove', [
                'scoreHolder' => $scoreHolder,
                'objective' => $objective,
            ]);
            return (bool) $result['removed'];
        }

        public function clearScores(string $objective): void {
            \java_call('scoreboard.scores.clear', ['objective' => $objective]);
        }

        public function getScores(string $objective): array {
            return \java_call('scoreboard.scores.list', ['objective' => $objective])['scores'];
        }
    }
}

namespace {
    use todium\CommandSender;
    use todium\PluginBase;
    use todium\Server;

    $GLOBALS['todium_plugins'] = [];
    $GLOBALS['todium_callbacks'] = [];
    $GLOBALS['todium_callback_owners'] = [];
    $GLOBALS['todium_listeners'] = [];
    $GLOBALS['todium_server'] = new Server();

    function todium_callback(callable $callback, ?string $owner = null): string {
        $id = bin2hex(random_bytes(16));
        $GLOBALS['todium_callbacks'][$id] = $callback;
        $GLOBALS['todium_callback_owners'][$id] = $owner;
        return $id;
    }

    function todium_listen(string $event, string $callback, string $owner): void {
        $GLOBALS['todium_listeners'][$callback] = ['event' => $event, 'owner' => $owner];
    }

    function todium_response($id, bool $ok, $result = null, ?string $error = null): void {
        $response = ['id' => $id, 'ok' => $ok];
        if ($ok) {
            $response['result'] = $result;
        } else {
            $response['error'] = $error;
        }
        fwrite(STDOUT, json_encode($response, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES) . "\n");
        fflush(STDOUT);
    }

    function java_call(string $method, array $params) {
        static $nextId = 1;
        $id = $nextId++;
        fwrite(STDOUT, json_encode([
            'javaCall' => ['id' => $id, 'method' => $method, 'params' => (object) $params],
        ], JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES) . "\n");
        fflush(STDOUT);
        $line = fgets(STDIN);
        if ($line === false) {
            throw new \RuntimeException('Java bridge closed');
        }
        $response = json_decode($line, true);
        if (!is_array($response) || ($response['id'] ?? null) !== $id) {
            throw new \RuntimeException('Invalid Java bridge response');
        }
        if (!($response['ok'] ?? false)) {
            throw new \RuntimeException($response['error'] ?? 'Java bridge call failed');
        }
        return $response['result'] ?? null;
    }

    function todium_plugin(string $name): array {
        if (!isset($GLOBALS['todium_plugins'][$name])) {
            throw new \RuntimeException('Unknown PHP plugin: ' . $name);
        }
        return $GLOBALS['todium_plugins'][$name];
    }

    $server = $GLOBALS['todium_server'];
    while (($line = fgets(STDIN)) !== false) {
        $request = json_decode($line, true);
        $id = $request['id'] ?? null;
        $action = $request['action'] ?? '';
        $params = $request['params'] ?? [];
        try {
            if (!is_array($request) || $id === null || !is_string($action)) {
                throw new \InvalidArgumentException('Invalid request');
            }
            switch ($action) {
                case 'ping':
                    $result = ['php' => PHP_VERSION, 'namespace' => 'todium'];
                    break;
                case 'loadPlugin':
                    $name = $params['name'];
                    $path = $params['path'];
                    if (!is_file($path)) {
                        throw new \RuntimeException('Plugin main file not found: ' . $path);
                    }
                    $returned = include $path;
                    $class = $params['class'] ?? null;
                    $plugin = null;
                    if ($returned instanceof PluginBase) {
                        $plugin = $returned;
                    } elseif (is_string($returned) && class_exists($returned)) {
                        $plugin = new $returned();
                    } elseif (is_string($class) && class_exists($class)) {
                        $plugin = new $class();
                    }
                    if (!$plugin instanceof PluginBase) {
                        throw new \RuntimeException('Plugin main must return a todium\\PluginBase object');
                    }
                    $plugin->initialize($server, $name);
                    $GLOBALS['todium_plugins'][$name] = ['instance' => $plugin, 'enabled' => false];
                    $result = ['name' => $name];
                    break;
                case 'enablePlugin':
                    $name = $params['name'];
                    $entry = todium_plugin($name);
                    if (!$entry['enabled']) {
                        $entry['instance']->onEnable();
                        $GLOBALS['todium_plugins'][$name]['enabled'] = true;
                    }
                    $result = ['name' => $name, 'enabled' => true];
                    break;
                case 'disablePlugin':
                    $name = $params['name'];
                    $entry = todium_plugin($name);
                    if ($entry['enabled']) {
                        $entry['instance']->onDisable();
                        $GLOBALS['todium_plugins'][$name]['enabled'] = false;
                    }
                    $result = ['name' => $name, 'enabled' => false];
                    break;
                case 'unloadPlugin':
                    $name = $params['name'];
                    $entry = todium_plugin($name);
                    if ($entry['enabled']) {
                        $entry['instance']->onDisable();
                    }
                    unset($GLOBALS['todium_plugins'][$name]);
                    foreach ($GLOBALS['todium_callback_owners'] as $callback => $owner) {
                        if ($owner === $name) {
                            unset($GLOBALS['todium_callbacks'][$callback],
                                $GLOBALS['todium_callback_owners'][$callback],
                                $GLOBALS['todium_listeners'][$callback]);
                        }
                    }
                    $result = ['name' => $name];
                    break;
                case 'command.execute':
                    $callback = $params['callback'];
                    if (!isset($GLOBALS['todium_callbacks'][$callback])) {
                        throw new \RuntimeException('Unknown PHP command callback');
                    }
                    $sender = new CommandSender($params['sender']);
                    $output = call_user_func($GLOBALS['todium_callbacks'][$callback], $sender, $params['arguments']);
                    $result = ['output' => is_string($output) ? $output : null];
                    break;
                case 'event.dispatch':
                    $event = $params['event'];
                    $data = $params['data'];
                    $results = [];
                    foreach ($GLOBALS['todium_callbacks'] as $callback => $handler) {
                        $registration = $GLOBALS['todium_listeners'][$callback] ?? null;
                        if ($registration !== null && $registration['event'] === $event) {
                            $results[] = call_user_func($handler, $data);
                        }
                    }
                    $result = ['results' => $results];
                    break;
                case 'task.run':
                    $callback = $params['callback'];
                    if (!isset($GLOBALS['todium_callbacks'][$callback])) {
                        throw new \RuntimeException('Unknown PHP task callback');
                    }
                    call_user_func($GLOBALS['todium_callbacks'][$callback]);
                    $result = ['executed' => true];
                    break;
                case 'shutdown':
                    foreach ($GLOBALS['todium_plugins'] as $name => $entry) {
                        if ($entry['enabled']) {
                            $entry['instance']->onDisable();
                        }
                    }
                    $GLOBALS['todium_plugins'] = [];
                    $GLOBALS['todium_callbacks'] = [];
                    $GLOBALS['todium_callback_owners'] = [];
                    $GLOBALS['todium_listeners'] = [];
                    $result = ['stopped' => true];
                    break;
                default:
                    throw new \RuntimeException('Unknown PHP action: ' . $action);
            }
            todium_response($id, true, $result);
        } catch (\Throwable $error) {
            todium_response($id, false, null, $error->getMessage());
        }
    }
}
