<?php
declare(strict_types=1);

namespace example\helloworld;

use todium\command\Command;
use todium\command\CommandSender;
use todium\event\Listener;
use todium\event\player\PlayerJoinEvent;
use todium\plugin\PluginBase;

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
