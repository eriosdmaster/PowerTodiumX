# Bedrock UI and scoreboard APIs

PowerTodiumX exposes standard Bedrock forms and an experimental Data-Driven UI (DDUI) bridge to PHP plugins. Standard forms use ModalFormRequest/Response packets. DDUI screens require a compatible JSON UI definition in a resource pack.

## Standard forms

The PHP worker provides:

- `pocketmine\form\SimpleForm`: title, content, buttons and optional URL/path images.
- `pocketmine\form\ModalForm`: yes/no decision form.
- `pocketmine\form\CustomForm`: label, input, toggle, dropdown, slider and step-slider elements.

Send forms with `Player::sendForm()`. Form IDs are generated automatically if omitted, or can be supplied explicitly. Responses are dispatched as `PlayerFormRespondedEvent`; `getResponse()` decodes the JSON response (integer for simple forms, boolean for modal forms, array for custom forms) or returns null when the player closes the form.

Example:

```php
use pocketmine\form\SimpleForm;
use pocketmine\form\CustomForm;
use pocketmine\event\Listener;
use pocketmine\event\player\PlayerFormRespondedEvent;
use pocketmine\event\player\PlayerJoinEvent;
use pocketmine\plugin\PluginBase;
use pocketmine\player\Player;

final class UiPlugin extends PluginBase implements Listener {
    protected function onEnable(): void {
        $this->getServer()->getPluginManager()->registerEvents($this, $this);
    }

    public function onJoin(PlayerJoinEvent $event): void {
        $event->getPlayer()->sendForm(
            (new SimpleForm("Server", "Choose an option"))->addButton("Profile")->addButton("Settings"),
            1001
        );
    }

    public function openSettings(Player $player): void {
        $player->sendForm(
            (new CustomForm("Settings"))
                ->addLabel("Player settings")
                ->addToggle("Particles", true)
                ->addDropdown("Language", ["Português", "English"], 0)
                ->addInput("Nickname", "Your name", $player->getName()),
            1002
        );
    }

    public function onForm(PlayerFormRespondedEvent $event): void {
        $response = $event->getResponse();
        if ($response === null) return;
        if ($event->getFormId() === 1001 && $response === 0) {
            $event->getPlayer()->sendMessage("Profile selected");
        }
    }
}
```

## Scoreboards

The scoreboard API supports fake-player sidebar entries, updates, line removal and objective removal:

```php
use pocketmine\scoreboard\ScoreboardAPI;

ScoreboardAPI::set("lobby", "Players online", 12);
ScoreboardAPI::set("lobby", "Map", 3);
ScoreboardAPI::display("Alex", "lobby");
ScoreboardAPI::removeLine("lobby", "Map");
ScoreboardAPI::clear("Alex");
ScoreboardAPI::removeObjective("lobby");
```

The same objective can be displayed to multiple players. Score changes synchronize to every viewer. Line identities are stable, and removal uses Bedrock's dedicated score-remove entry action.

## Experimental DDUI

DDUI requires a screen definition in a resource pack's JSON UI files and a client version that supports the screen and DataStore schema. The current 2259 bridge supports reactive string, boolean and numeric (double) values:

```php
$player->openDataDrivenScreen(
    "server_form:shop",
    900,
    1,
    ["shop_title" => "Shop", "balance" => 120.5, "can_buy" => true]
);

$player->setDataDrivenValue("balance", 95.0);
$player->closeDataDrivenScreen();
```

Client changes are delivered to `PlayerDataDrivenScreenUpdateEvent` with variable name, value and type. Screen closure is delivered through `PlayerDataDrivenScreenClosedEvent`.

**Compatibility warning:** DDUI is experimental. The PowerNukkitX tracker reports that DDUI screens are disabled on Bedrock protocol 2259 because DataStore fields changed. PowerTodiumX has a protocol-2259 serializer and an initial server-side bridge, but this has not yet been validated against a real 1.26.70 client. A resource pack must provide the referenced screen definition; the API does not synthesize JSON UI layouts. Use standard forms for production UI until client interoperability is verified.