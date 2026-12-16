<?php
declare(strict_types=1);

namespace example\\helloworld;

use pocketmine\\command\\Command;
use pocketmine\\command\\CommandSender;
use pocketmine\\event\\Listener;
use pocketmine\\event\\player\\PlayerJoinEvent;
use pocketmine\\plugin\\PluginBase;

final class Main extends PluginBase implements Listener{
    protected function onEnable() : void{
        $this->getLogger()->info("HelloWorld enabled");
        $this->getServer()->getPluginManager()->registerEvents($this, $this);
    }

    public function onJoin(PlayerJoinEvent $event) : void{
        $event->getPlayer()->sendMessage("Welcome to PowerTodiumX!");
    }

    public function onCommand(CommandSender $sender, Command $command, string $label, array $args) : bool{
        if(strtolower($command->getName()) !== "hello"){
            return false;
        }
        $sender->sendMessage("Hello from a PHP plugin!");
        return true;
    }
}
