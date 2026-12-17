<?php
declare(strict_types=1);

namespace example\customcontent;

use pocketmine\command\Command;
use pocketmine\command\CommandSender;
use pocketmine\event\Listener;
use pocketmine\player\Player;
use pocketmine\plugin\PluginBase;
use pocketmine\item\CustomItemRegistry;
use pocketmine\block\CustomBlockRegistry;

final class Main extends PluginBase implements Listener{
    protected function onEnable() : void{
        CustomItemRegistry::register(
            "demo:power_gem",
            "Power Gem",
            16,
            0,
            [
                "minecraft:icon" => ["textures" => ["default" => "power_gem"]],
                "minecraft:display_name" => ["value" => "Power Gem"]
            ]
        );
        CustomBlockRegistry::register(
            "demo:glowing_block",
            "Glowing Block",
            2.0,
            6.0,
            true,
            false,
            ["demo:active" => true]
        );
        $this->getLogger()->info("Registered demo:power_gem and demo:glowing_block");
    }

    public function onCommand(CommandSender $sender, Command $command, string $label, array $args) : bool{
        if(strtolower($command->getName()) !== "customcontent"){
            return false;
        }
        if(!$sender instanceof Player){
            $sender->sendMessage("Run this command in-game.");
            return true;
        }
        $added=$sender->getInventory()->addItem("demo:power_gem",1);
        $sender->sendMessage($added ? "You received a Power Gem." : "Your inventory is full.");
        return true;
    }
}
