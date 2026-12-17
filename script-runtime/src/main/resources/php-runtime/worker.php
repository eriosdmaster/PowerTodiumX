<?php
declare(strict_types=1);

/* PowerTodiumX PHP plugin worker. PHP plugins are trusted code, not sandboxed. */
namespace {
    ob_start(static function(string $output): string { if($output!=='') error_log($output); return ''; });
    function ptx_write(array $v): void { fwrite(STDOUT, json_encode($v, JSON_UNESCAPED_SLASHES|JSON_UNESCAPED_UNICODE|JSON_THROW_ON_ERROR)."\n"); fflush(STDOUT); }
    function ptx_read(): array { $line=fgets(STDIN); if($line===false) throw new \RuntimeException("Host disconnected"); return json_decode($line,true,512,JSON_THROW_ON_ERROR); }
    function ptx_call(string $method,array $args=[]): mixed {
        static $id=0; $request=++$id; ptx_write(["type"=>"host_call","id"=>$request,"method"=>$method,"arguments"=>$args]);
        $reply=ptx_read(); if(($reply["type"]??"")!=="host_result"||($reply["id"]??null)!==$request) throw new \RuntimeException("Invalid host RPC reply");
        if(!($reply["ok"]??false)) throw new \RuntimeException($reply["error"]??"Host API call failed"); return $reply["value"]??null;
    }
}
namespace pocketmine\form {
    interface Form extends \JsonSerializable {}
    final class SimpleForm implements Form {
        private array $buttons=[];
        public function __construct(private string $title,private string $content=""){}
        public function setTitle(string $title):self{$this->title=$title;return $this;}
        public function setContent(string $content):self{$this->content=$content;return $this;}
        public function addButton(string $text,?string $image=null,string $imageType="url"):self{
            $button=["text"=>$text];
            if($image!==null)$button["image"]=["type"=>$imageType,"data"=>$image];
            $this->buttons[]=$button;return $this;
        }
        public function jsonSerialize():array{return ["type"=>"form","title"=>$this->title,"content"=>$this->content,"buttons"=>$this->buttons];}
    }
    final class ModalForm implements Form {
        public function __construct(private string $title,private string $content="",private string $yesText="Yes",private string $noText="No"){}
        public function setButtons(string $yes,string $no):self{$this->yesText=$yes;$this->noText=$no;return $this;}
        public function jsonSerialize():array{return ["type"=>"modal","title"=>$this->title,"content"=>$this->content,"button1"=>$this->yesText,"button2"=>$this->noText];}
    }
    final class CustomForm implements Form {
        private array $elements=[];
        public function __construct(private string $title){}
        public function addLabel(string $text):self{$this->elements[]=["type"=>"label","text"=>$text];return $this;}
        public function addInput(string $text,string $placeholder="",string $default=""):self{$this->elements[]=["type"=>"input","text"=>$text,"placeholder"=>$placeholder,"default"=>$default];return $this;}
        public function addToggle(string $text,bool $default=false):self{$this->elements[]=["type"=>"toggle","text"=>$text,"default"=>$default];return $this;}
        public function addDropdown(string $text,array $options,int $default=0):self{
            if($options===[]||$default<0||$default>=count($options))throw new \InvalidArgumentException("Invalid dropdown options/default");
            $this->elements[]=["type"=>"dropdown","text"=>$text,"options"=>array_values($options),"default"=>$default];return $this;
        }
        public function addSlider(string $text,float $min,float $max,float $step=1,float $default=0):self{
            if($max<=$min||$step<=0||$default<$min||$default>$max)throw new \InvalidArgumentException("Invalid slider range");
            $this->elements[]=["type"=>"slider","text"=>$text,"min"=>$min,"max"=>$max,"step"=>$step,"default"=>$default];return $this;
        }
        public function addStepSlider(string $text,array $steps,int $default=0):self{
            if($steps===[]||$default<0||$default>=count($steps))throw new \InvalidArgumentException("Invalid step slider options/default");
            $this->elements[]=["type"=>"step_slider","text"=>$text,"steps"=>array_values($steps),"default"=>$default];return $this;
        }
        public function jsonSerialize():array{return ["type"=>"custom_form","title"=>$this->title,"content"=>$this->elements];}
    }
}
namespace pocketmine\scoreboard {
    final class ScoreboardAPI {
        public static function set(string $objective,string $entry,int $score):void {
            \ptx_call("scoreboard.set",["objective"=>$objective,"entry"=>$entry,"score"=>$score]);
        }
        public static function display(string $player,string $objective):void {
            \ptx_call("scoreboard.display",["name"=>$player,"objective"=>$objective]);
        }
        public static function clear(\pocketmine\player\Player|string $player):void {
            \ptx_call("scoreboard.clear",["name"=>$player instanceof \pocketmine\player\Player?$player->getName():$player]);
        }
        public static function removeLine(string $objective,string $entry):void {
            \ptx_call("scoreboard.remove",["objective"=>$objective,"entry"=>$entry]);
        }
        public static function removeObjective(string $objective):void {
            \ptx_call("scoreboard.removeObjective",["objective"=>$objective]);
        }
    }
}
namespace pocketmine\resourcepacks {
    final class ResourcePackAPI {
        public static function reload():int {
            return (int)\ptx_call("resourcepacks.reload");
        }
        public static function getPacks():array {
            $packs=\ptx_call("resourcepacks.list");
            return is_array($packs)?$packs:[];
        }
    }
}
namespace pocketmine\entity {
    final class EntityAPI {
        public static function spawn(string $identifier,float $x,float $y,float $z):?string {
            $id=\ptx_call("entity.spawn",["identifier"=>$identifier,"x"=>$x,"y"=>$y,"z"=>$z]);
            return is_string($id)?$id:null;
        }
        public static function get(string $id):?array {
            $entity=\ptx_call("entity.get",["id"=>$id]);
            return is_array($entity)?$entity:null;
        }
        public static function getAll(?string $identifier=null):array {
            $entities=\ptx_call("entity.list",["identifier"=>$identifier??""]);
            return is_array($entities)?$entities:[];
        }
        public static function count(?string $identifier=null):int {
            return (int)\ptx_call("entity.count",["identifier"=>$identifier??""]);
        }
        public static function damage(string $id,float $amount):bool {
            if(!is_finite($amount)||$amount<=0)return false;
            return (bool)\ptx_call("entity.damage",["id"=>$id,"amount"=>$amount]);
        }
        public static function remove(string $id):bool {
            return (bool)\ptx_call("entity.remove",["id"=>$id]);
        }
    }
}
namespace pocketmine\entity {
    final class VillagerTradeAPI {
        public static function open(\pocketmine\player\Player $player,string $villagerId,string $table,int $tier=0):bool {
            return (bool)\ptx_call("villager.trade.open",["name"=>$player->getName(),"villagerId"=>$villagerId,"table"=>$table,"tier"=>$tier]);
        }
        public static function getOffers(\pocketmine\player\Player $player):array {
            $offers=\ptx_call("villager.trade.offers",["name"=>$player->getName()]);
            return is_array($offers)?$offers:[];
        }
        public static function execute(\pocketmine\player\Player $player,string $villagerId,int $offer):bool {
            return (bool)\ptx_call("villager.trade.execute",["name"=>$player->getName(),"villagerId"=>$villagerId,"offer"=>$offer]);
        }
        public static function close(\pocketmine\player\Player $player):void {
            \ptx_call("villager.trade.close",["name"=>$player->getName()]);
        }
    }
}
namespace pocketmine\inventory {
    final class ContainerAPI {
        public static function create(int $size=27):?string {
            $hex=bin2hex(random_bytes(16));
            $id=substr($hex,0,8)."-".substr($hex,8,4)."-".substr($hex,12,4)."-".substr($hex,16,4)."-".substr($hex,20,12);
            $result=\ptx_call("container.create",["id"=>$id,"size"=>$size]);
            return is_string($result)?$result:null;
        }
        public static function deposit(\pocketmine\player\Player $player,string $container,int $playerSlot,int $containerSlot,int $amount,int $revision):bool {
            return (bool)\ptx_call("container.transfer",["name"=>$player->getName(),"container"=>$container,"playerSlot"=>$playerSlot,"containerSlot"=>$containerSlot,"amount"=>$amount,"revision"=>$revision]);
        }
        public static function open(\pocketmine\player\Player $player,string $container,int $windowId=1):bool {
            return (bool)\ptx_call("container.open",["name"=>$player->getName(),"id"=>$container,"windowId"=>$windowId]);
        }
        public static function openVirtual(\pocketmine\player\Player $player,string $container,int $windowId=1,string $title=""):bool {
            return (bool)\ptx_call("container.openVirtual",["name"=>$player->getName(),"id"=>$container,"windowId"=>$windowId,"title"=>$title]);
        }
        public static function closeVirtual(\pocketmine\player\Player $player,int $windowId):void {
            \ptx_call("container.closeVirtual",["name"=>$player->getName(),"windowId"=>$windowId]);
        }
        public static function closeWindow(\pocketmine\player\Player $player,int $windowId):bool {
            return (bool)\ptx_call("container.closeWindow",["name"=>$player->getName(),"windowId"=>$windowId]);
        }
        public static function close(string $container):bool {
            return (bool)\ptx_call("container.close",["id"=>$container]);
        }
        public static function withdraw(\pocketmine\player\Player $player,string $container,int $playerSlot,int $containerSlot,int $amount,int $revision):bool {
            return (bool)\ptx_call("container.withdraw",["name"=>$player->getName(),"container"=>$container,"playerSlot"=>$playerSlot,"containerSlot"=>$containerSlot,"amount"=>$amount,"revision"=>$revision]);
        }
    }
}
namespace pocketmine\crafting {
    final class CraftingAPI {
        public static function craft(\pocketmine\player\Player $player,string $recipe):bool {
            return (bool)\ptx_call("crafting.craft",["name"=>$player->getName(),"recipe"=>$recipe]);
        }
    }
}
namespace pocketmine\item {
    final class CustomItemRegistry {
        public static function register(string $identifier,string $displayName,int $maxStackSize=64,int $maxDamage=0,array $components=[]):bool {
            return (bool)\ptx_call("items.register",[
                "identifier"=>$identifier,"displayName"=>$displayName,"maxStackSize"=>$maxStackSize,
                "maxDamage"=>$maxDamage,"components"=>$components
            ]);
        }
        public static function count():int { return (int)\ptx_call("items.count"); }
    }
}
namespace pocketmine\block {
    final class CustomBlockRegistry {
        public static function register(string $identifier,string $displayName,float $hardness=1.0,float $resistance=1.0,
                                         bool $solid=true,bool $transparent=false,array $states=[]):bool {
            return (bool)\ptx_call("blocks.register",[
                "identifier"=>$identifier,"displayName"=>$displayName,"hardness"=>$hardness,
                "resistance"=>$resistance,"solid"=>$solid,"transparent"=>$transparent,"states"=>$states
            ]);
        }
        public static function count():int { return (int)\ptx_call("blocks.count"); }
    }
}
namespace pocketmine\event {
    class Event { public function __construct(protected array $data=[]){} public function getData():array{return $this->data;} }
    interface Listener {}
    interface Cancellable { public function isCancelled():bool; public function cancel():void; }
    class CancellableEvent extends Event implements Cancellable { private bool $cancelled=false; public function isCancelled():bool{return $this->cancelled;} public function cancel():void{$this->cancelled=true;} }
}
namespace pocketmine\command {
    class CommandSender {
        public function __construct(protected array $data=[]){}
        public function getName():string{return (string)($this->data["name"]??"Console");}
        public function sendMessage(string $message):void{\ptx_call("sender.sendMessage",["name"=>$this->getName(),"message"=>$message]);}
        public function hasPermission(string $permission):bool{return (bool)\ptx_call("sender.hasPermission",["name"=>$this->getName(),"permission"=>$permission,"op"=>$this->isOp()]);}
        public function isOp():bool{return (bool)($this->data["op"]??false);}
    }
    class Command {
        public function __construct(protected string $name,protected string $description="",protected string $usage="",protected array $aliases=[],protected ?string $permission=null){}
        public function getName():string{return $this->name;} public function getDescription():string{return $this->description;}
        public function getUsage():string{return $this->usage;} public function getAliases():array{return $this->aliases;}
        public function getPermission():?string{return $this->permission;}
    }
}
namespace pocketmine\player {
        class PlayerInventory {
        public function __construct(private string $playerName){}
        public function addItem(string $identifier,int $count=1,int $damage=0):bool {
            return (bool)\ptx_call("inventory.add",["name"=>$this->playerName,"item"=>$identifier,"count"=>$count,"damage"=>$damage]);
        }
        public function removeItem(string $identifier,int $count=1):bool {
            return (bool)\ptx_call("inventory.remove",["name"=>$this->playerName,"item"=>$identifier,"count"=>$count]);
        }
        public function setItem(int $slot,?string $identifier,int $count=1,int $damage=0):bool {
            return (bool)\ptx_call("inventory.setSlot",["name"=>$this->playerName,"slot"=>$slot,"item"=>$identifier??"","count"=>$count,"damage"=>$damage]);
        }
        public function getContents():array {
            $items=\ptx_call("inventory.contents",["name"=>$this->playerName]);
            return is_array($items)?$items:[];
        }
    }
class Player extends \pocketmine\command\CommandSender {
        public function getXuid():string{return (string)($this->data["xuid"]??"");}
        public function getUniqueId():string{return (string)($this->data["uuid"]??"");}
        public function getWorldName():string{return (string)($this->data["world"]??"");}
        public function getHealth():float{return (float)($this->data["health"]??20);}
        public function getPosition():array{return ["x"=>(float)($this->data["x"]??0),"y"=>(float)($this->data["y"]??64),"z"=>(float)($this->data["z"]??0)];}
        public function getInventory():PlayerInventory{return new PlayerInventory($this->getName());}
        public function teleport(array $position):bool{return (bool)\ptx_call("player.teleport",["name"=>$this->getName(),"position"=>$position]);}
        public function kick(string $reason):void{\ptx_call("player.kick",["name"=>$this->getName(),"reason"=>$reason]);}
        public function sendForm(\pocketmine\form\Form|array $form,?int $formId=null):int {
            static $nextFormId=1;
            $formId??=$nextFormId++;
            $data=$form instanceof \JsonSerializable?$form->jsonSerialize():$form;
            return (int)\ptx_call("player.sendForm",["name"=>$this->getName(),"json"=>json_encode($data,JSON_THROW_ON_ERROR),"formId"=>$formId]);
        }
        public function openDataDrivenScreen(string $screenId,int $formId,int $dataInstanceId=0,array $variables=[]):bool {
            return (bool)\ptx_call("ddui.open",["name"=>$this->getName(),"screenId"=>$screenId,"formId"=>$formId,"dataInstanceId"=>$dataInstanceId,"variables"=>$variables]);
        }
        public function setDataDrivenValue(string $variable,mixed $value):bool {
            return (bool)\ptx_call("ddui.set",["name"=>$this->getName(),"variable"=>$variable,"value"=>$value]);
        }
        public function closeDataDrivenScreen():bool {
            return (bool)\ptx_call("ddui.close",["name"=>$this->getName()]);
        }
    }
}
namespace pocketmine\event\player {
    class PlayerEvent extends \pocketmine\event\Event { public function getPlayer():\pocketmine\player\Player{return new \pocketmine\player\Player($this->data["player"]??[]);} }
    class PlayerJoinEvent extends PlayerEvent { public function getJoinMessage():string{return (string)($this->data["joinMessage"]??"");} public function setJoinMessage(string $m):void{$this->data["joinMessage"]=$m;} }
    class PlayerQuitEvent extends PlayerEvent {}
    class PlayerChatEvent extends \pocketmine\event\CancellableEvent {
        public function getPlayer():\pocketmine\player\Player{return new \pocketmine\player\Player($this->data["player"]??[]);}
        public function getMessage():string{return (string)($this->data["message"]??"");}
        public function setMessage(string $m):void{$this->data["message"]=$m;}
    }
}
namespace pocketmine\event\block {
    class BlockEvent extends \pocketmine\event\Event {
        public function getBlock():array{return $this->data["block"]??[];}
        public function getPlayer():\pocketmine\player\Player{return new \pocketmine\player\Player($this->data["player"]??[]);}
    }
    class BlockBreakEvent extends BlockEvent implements \pocketmine\event\Cancellable {
        private bool $cancelled=false;
        public function isCancelled():bool{return $this->cancelled;}
        public function cancel():void{$this->cancelled=true;}
    }
    class BlockPlaceEvent extends BlockEvent implements \pocketmine\event\Cancellable {
        private bool $cancelled=false;
        public function isCancelled():bool{return $this->cancelled;}
        public function cancel():void{$this->cancelled=true;}
    }
}
namespace pocketmine\event\player {
    class PlayerMoveEvent extends PlayerEvent implements \pocketmine\event\Cancellable {
        private bool $cancelled=false;
        public function isCancelled():bool{return $this->cancelled;}
        public function cancel():void{$this->cancelled=true;}
        public function getFrom():array{return $this->data["from"]??[];}
        public function getTo():array{return $this->data["to"]??[];}
    }
    class PlayerTeleportEvent extends PlayerMoveEvent {}
}
namespace pocketmine\event\player {
    class PlayerFormRespondedEvent extends PlayerEvent {
        public function getFormId():int{return (int)($this->data["formId"]??-1);}
        public function getResponse():mixed{$value=$this->data["response"]??null;if(!is_string($value))return $value;$decoded=json_decode($value,true);return json_last_error()===JSON_ERROR_NONE?$decoded:null;}
    }
}
namespace pocketmine\event\player {
    class PlayerDataDrivenScreenUpdateEvent extends PlayerEvent {
        public function getVariableName():string{return (string)($this->data["variableName"]??"");}
        public function getValue():mixed{return $this->data["value"]??null;}
        public function getValueType():string{return (string)($this->data["valueType"]??"");}
    }
    class PlayerDataDrivenScreenClosedEvent extends PlayerEvent {
        public function getFormId():int{return (int)($this->data["formId"]??-1);}
        public function getReason():string{return (string)($this->data["reason"]??"");}
    }
}
namespace pocketmine\event\player {
    class PlayerDeathEvent extends PlayerEvent {}
}
namespace pocketmine\event\entity {
    class EntityEvent extends \pocketmine\event\Event { public function getEntity():array{return $this->data["entity"]??[];} }
    class EntitySpawnEvent extends EntityEvent {}
    class EntityLootEvent extends EntityEvent { public function getDrops():array{return $this->data["drops"]??[];} }
    class EntityDamageEvent extends \pocketmine\event\CancellableEvent {
        public function getEntity():array{return $this->data["entity"]??[];}
        public function getFinalDamage():float{return (float)($this->data["damage"]??0);}
        public function getCause():string{return (string)($this->data["cause"]??"custom");}
    }
}
namespace pocketmine\event\server {
    class ServerStartedEvent extends \pocketmine\event\Event {}
    class ServerStopEvent extends \pocketmine\event\Event {}
}
namespace pocketmine\plugin {
    class PluginDescription {
        public function __construct(private array $data){}
        public function getName():string{return (string)$this->data["name"];}
        public function getVersion():string{return (string)($this->data["version"]??"1.0.0");}
        public function getMain():string{return (string)$this->data["main"];}
        public function getApi():string{return (string)($this->data["api"]??"1.0.0");}
        public function getCommands():array{return $this->data["commands"]??[];}
        public function getPermissions():array{return $this->data["permissions"]??[];}
    }
    class PluginLogger {
        public function __construct(private string $name){}
        public function info(string $m):void{\ptx_call("logger.info",["plugin"=>$this->name,"message"=>$m]);}
        public function warning(string $m):void{\ptx_call("logger.warning",["plugin"=>$this->name,"message"=>$m]);}
        public function error(string $m):void{\ptx_call("logger.error",["plugin"=>$this->name,"message"=>$m]);}
        public function debug(string $m):void{\ptx_call("logger.debug",["plugin"=>$this->name,"message"=>$m]);}
    }
    class PluginScheduler {
        private array $tasks=[]; private int $nextId=1;
        public function __construct(private string $plugin){}
        private function add(callable $call,int $delay,int $period):int{$id=$this->nextId++;$now=(int)\ptx_call("scheduler.currentTick");$this->tasks[$id]=["call"=>$call,"next"=>$now+$delay,"period"=>$period];return $id;}
        public function scheduleTask(callable $task):int{return $this->add($task,1,0);}
        public function scheduleDelayedTask(callable $task,int $delay):int{return $this->add($task,max(1,$delay),0);}
        public function scheduleRepeatingTask(callable $task,int $period):int{return $this->add($task,max(1,$period),max(1,$period));}
        public function cancelTask(int $id):void{unset($this->tasks[$id]);}
        public function cancelAllTasks():void{$this->tasks=[];}
        public function __ptxTick(int $tick):void{foreach($this->tasks as $id=>$task){if($tick<$task["next"])continue;try{($task["call"])();}catch(\Throwable $e){\ptx_call("logger.error",["plugin"=>$this->plugin,"message"=>"Task error: ".$e->getMessage()]);}if($task["period"]===0)unset($this->tasks[$id]);else{$this->tasks[$id]["next"]=$tick+$task["period"];}}}
    }
    class PluginManager {
        private array $listeners=[];
        public function registerEvents(\pocketmine\event\Listener $listener,PluginBase $plugin):void{
            foreach((new \ReflectionObject($listener))->getMethods(\ReflectionMethod::IS_PUBLIC) as $method){
                if($method->isStatic()||$method->getNumberOfParameters()<1)continue;
                $type=$method->getParameters()[0]->getType();
                if(!$type instanceof \ReflectionNamedType||$type->isBuiltin())continue;
                $event=$type->getName();if(!is_a($event,\pocketmine\event\Event::class,true))continue;
                $this->listeners[$event][]=[$listener,$method->getName()];
                \ptx_call("events.register",["plugin"=>$plugin->getName(),"event"=>$event,"method"=>$method->getName()]);
            }
        }
        public function getPlugin(string $name):?PluginBase{return $GLOBALS["ptx_plugins"][strtolower($name)]??null;}
        public function getPlugins():array{return array_values($GLOBALS["ptx_plugins"]??[]);}
        public function __ptxDispatch(string $event,array $data):void{
            foreach($this->listeners[$event]??[] as [$listener,$method]){
                $instance=new $event($data);$listener->$method($instance);
                if($instance instanceof \pocketmine\event\Cancellable)\ptx_call("events.cancelled",["event"=>$event,"cancelled"=>$instance->isCancelled()]);
            }
        }
    }
    class Server {
        private static ?Server $instance=null; private PluginManager $manager;
        public function __construct(){$this->manager=new PluginManager();self::$instance=$this;}
        public static function getInstance():Server{return self::$instance??new Server();}
        public function getPluginManager():PluginManager{return $this->manager;}
        public function getName():string{return (string)\ptx_call("server.name");}
        public function getVersion():string{return (string)\ptx_call("server.version");}
        public function getOnlinePlayers():array{return \ptx_call("server.onlinePlayers")??[];}
        public function getPlayerExact(string $name):?\pocketmine\player\Player{$p=\ptx_call("server.getPlayer",["name"=>$name]);return is_array($p)?new \pocketmine\player\Player($p):null;}
        public function dispatchCommand(\pocketmine\command\CommandSender $sender,string $command):bool{return (bool)\ptx_call("server.dispatchCommand",["sender"=>$sender->getName(),"command"=>$command]);}
    }
    abstract class PluginBase {
        private bool $enabled=false;private string $name="";private string $dataFolder="";
        private PluginDescription $description;private PluginLogger $logger;private PluginScheduler $scheduler;
        final public function __ptxInit(array $description,string $dataFolder):void{
            $this->description=new PluginDescription($description);$this->name=$this->description->getName();$this->dataFolder=$dataFolder;
            $this->logger=new PluginLogger($this->name);$this->scheduler=new PluginScheduler($this->name);
            if(!is_dir($dataFolder))mkdir($dataFolder,0775,true);Server::getInstance();$this->onLoad();
        }
        final public function __ptxEnable():void{$this->enabled=true;$this->onEnable();}
        final public function __ptxDisable():void{if($this->enabled)$this->onDisable();$this->enabled=false;$this->scheduler->cancelAllTasks();}
        final public function __ptxTick(int $tick):void{$this->scheduler->__ptxTick($tick);}
        protected function onLoad():void{} protected function onEnable():void{} protected function onDisable():void{}
        public function onCommand(\pocketmine\command\CommandSender $sender,\pocketmine\command\Command $command,string $label,array $args):bool{return false;}
        final public function isEnabled():bool{return $this->enabled;} final public function isDisabled():bool{return !$this->enabled;}
        final public function getName():string{return $this->name;} final public function getDescription():PluginDescription{return $this->description;}
        final public function getDataFolder():string{return $this->dataFolder;} final public function getLogger():PluginLogger{return $this->logger;}
        final public function getScheduler():PluginScheduler{return $this->scheduler;} final public function getServer():Server{return Server::getInstance();}
        public function getConfig():array{return [];} public function saveDefaultConfig():bool{return false;} public function saveConfig():void{} public function reloadConfig():void{}
    }
}
namespace {
    $plugins=[];$boot=ptx_read();if(($boot["type"]??"")!=="boot")throw new \RuntimeException("Expected boot frame");
    foreach($boot["plugins"]??[] as $meta){
        try{
            $root=rtrim((string)$meta["path"],DIRECTORY_SEPARATOR);$src=$root.DIRECTORY_SEPARATOR."src";
            if(is_dir($src)){ $it=new \RecursiveIteratorIterator(new \RecursiveDirectoryIterator($src,\FilesystemIterator::SKIP_DOTS));foreach($it as $file)if($file->isFile()&&strtolower($file->getExtension())==="php")require_once $file->getPathname(); }
            $class=(string)$meta["main"];if(!class_exists($class))throw new \RuntimeException("Main class not found: ".$class);
            $plugin=new $class();if(!$plugin instanceof \pocketmine\plugin\PluginBase)throw new \RuntimeException("Main class must extend pocketmine\\plugin\\PluginBase");
            $plugin->__ptxInit($meta,(string)$meta["dataFolder"]);$plugins[strtolower($plugin->getName())]=$plugin;$GLOBALS["ptx_plugins"]=$plugins;$plugin->__ptxEnable();
            ptx_write(["type"=>"plugin_loaded","name"=>$plugin->getName()]);
        }catch(\Throwable $e){ptx_write(["type"=>"plugin_error","name"=>$meta["name"]??"unknown","error"=>$e->getMessage()]);}
    }
    $GLOBALS["ptx_plugins"]=$plugins;ptx_write(["type"=>"boot_result","loaded"=>array_keys($plugins)]);
    while(($line=fgets(STDIN))!==false){
        $id=null;
        try{$msg=json_decode($line,true,512,JSON_THROW_ON_ERROR);$id=$msg["id"]??null;$action=$msg["action"]??"";
            if($action==="dispatch_event"){\pocketmine\plugin\Server::getInstance()->getPluginManager()->__ptxDispatch((string)$msg["event"],$msg["data"]??[]);ptx_write(["type"=>"result","id"=>$id,"ok"=>true,"value"=>null]);}
            elseif($action==="dispatch_command"){$senderData=$msg["sender"]??[];$sender=(($senderData["type"]??"")==="player")?new \pocketmine\player\Player($senderData):new \pocketmine\command\CommandSender($senderData);$command=new \pocketmine\command\Command((string)$msg["name"]);$handled=false;foreach($plugins as $plugin){if(isset($msg["owner"])&&strtolower($plugin->getName())!==strtolower((string)$msg["owner"]))continue;if($plugin->onCommand($sender,$command,(string)$msg["name"],$msg["args"]??[])){$handled=true;break;}}ptx_write(["type"=>"result","id"=>$id,"ok"=>true,"value"=>$handled]);}
            elseif($action==="tick"){foreach($plugins as $plugin)$plugin->__ptxTick((int)$msg["tick"]);ptx_write(["type"=>"result","id"=>$id,"ok"=>true,"value"=>null]);}
            elseif($action==="shutdown"){foreach(array_reverse($plugins) as $plugin)$plugin->__ptxDisable();ptx_write(["type"=>"result","id"=>$id,"ok"=>true,"value"=>null]);break;}
            else ptx_write(["type"=>"result","id"=>$id,"ok"=>false,"error"=>"Unknown action"]);
        }catch(\Throwable $e){ptx_write(["type"=>"result","id"=>$id,"ok"=>false,"error"=>$e->getMessage()]);}
    }
}
