<?php
declare(strict_types=1);

namespace example\uidemo;

use pocketmine\event\Listener;
use pocketmine\event\player\PlayerFormRespondedEvent;
use pocketmine\event\player\PlayerJoinEvent;
use pocketmine\form\SimpleForm;
use pocketmine\plugin\PluginBase;
use pocketmine\scoreboard\ScoreboardAPI;

final class Main extends PluginBase implements Listener {
    protected function onEnable(): void {
        $this->getServer()->getPluginManager()->registerEvents($this, $this);
    }

    public function onJoin(PlayerJoinEvent $event): void {
        $player = $event->getPlayer();
        $player->sendForm(
            (new SimpleForm("PowerTodiumX", "Welcome! Choose an option."))
                ->addButton("Profile")
                ->addButton("Settings"),
            1001
        );

        ScoreboardAPI::set("lobby", "Players online", count($this->getServer()->getOnlinePlayers()));
        ScoreboardAPI::set("lobby", "Welcome", 1);
        ScoreboardAPI::display($player->getName(), "lobby");
    }

    public function onForm(PlayerFormRespondedEvent $event): void {
        if ($event->getFormId() !== 1001) return;
        $response = $event->getResponse();
        if ($response === null) return;
        $event->getPlayer()->sendMessage("Selected button: " . (string)$response);
    }
}
