'use strict';

var __powertodiumOutput = [];
var __powertodiumErrors = [];
var __powertodiumCallbacks = new Map();
var __powertodiumListeners = new Map();
var __powertodiumModules = new Map();
var __powertodiumOwner = 'server';
var __powertodiumNextCallback = 1;

function __powertodiumFormat(value) {
    if (typeof value === 'string') return value;
    if (value === undefined) return 'undefined';
    if (value === null) return 'null';
    try {
        const json = JSON.stringify(value);
        return json === undefined ? String(value) : json;
    } catch (_) {
        return String(value);
    }
}

function __powertodiumResetOutput() {
    __powertodiumOutput = [];
    __powertodiumErrors = [];
}

function __powertodiumPrint(target, values) {
    for (const value of values) target.push(__powertodiumFormat(value));
}

globalThis.console = {
    log: function (...values) { __powertodiumPrint(__powertodiumOutput, values); },
    info: function (...values) { __powertodiumPrint(__powertodiumOutput, values); },
    warn: function (...values) { __powertodiumPrint(__powertodiumErrors, values); },
    error: function (...values) { __powertodiumPrint(__powertodiumErrors, values); }
};

function __powertodiumJavaCall(method, params) {
    const response = globalThis.__powertodiumJava(method, JSON.stringify(params || {}));
    if (typeof response !== 'string') throw new Error('Invalid Java bridge response for ' + method);
    return JSON.parse(response);
}

function __powertodiumSetOwner(name) {
    __powertodiumOwner = String(name);
}

function __powertodiumCallbackId(callback, owner) {
    if (typeof callback !== 'function') throw new Error('JavaScript callback must be a function');
    const id = 'callback-' + __powertodiumNextCallback++;
    __powertodiumCallbacks.set(id, { callback, owner });
    return id;
}

function __powertodiumRunCallback(id, argsJson, silent) {
    const entry = __powertodiumCallbacks.get(id);
    if (!entry) throw new Error('Unknown JavaScript callback: ' + id);
    const args = JSON.parse(argsJson || '[]');
    if (!Array.isArray(args)) throw new Error('JavaScript callback arguments must be an array');
    const previous = __powertodiumOwner;
    __powertodiumOwner = entry.owner;
    try {
        const result = entry.callback.apply(undefined, args);
        return silent === true ? true : result;
    } finally {
        __powertodiumOwner = previous;
    }
}

function __powertodiumEventSource(name) {
    return {
        subscribe: function (callback) {
            const id = __powertodiumCallbackId(callback, __powertodiumOwner);
            __powertodiumListeners.set(id, { event: String(name), callback: id, owner: __powertodiumOwner });
            __powertodiumJavaCall('events.listen', {
                owner: __powertodiumOwner,
                event: String(name),
                callback: id
            });
            return id;
        }
    };
}

var __powertodiumAfterEvents = new Proxy({}, {
    get: function (_, name) { return __powertodiumEventSource(name); }
});

function __powertodiumDimension(worldId) {
    return {
        getBlock: function (location) {
            return __powertodiumJavaCall('world.getBlock', {
                world: worldId, x: location.x, y: location.y, z: location.z
            });
        },
        setBlock: function (location, block) {
            return __powertodiumJavaCall('world.setBlock', {
                world: worldId,
                x: location.x,
                y: location.y,
                z: location.z,
                typeId: block.typeId,
                states: block.states || {},
                properties: block.properties || {}
            });
        },
        breakBlock: function (location) {
            return __powertodiumJavaCall('world.breakBlock', {
                world: worldId, x: location.x, y: location.y, z: location.z
            });
        },
        getTime: function () {
            return __powertodiumJavaCall('world.getTime', { world: worldId });
        },
        setTime: function (time) {
            return __powertodiumJavaCall('world.setTime', { world: worldId, time: time });
        },
        getWeather: function () {
            return __powertodiumJavaCall('world.getWeather', { world: worldId });
        },
        setWeather: function (weather) {
            return __powertodiumJavaCall('world.setWeather', { world: worldId, weather: String(weather) });
        },
        getSpawn: function () {
            return __powertodiumJavaCall('world.getSpawn', { world: worldId });
        },
        setSpawn: function (location) {
            return __powertodiumJavaCall('world.setSpawn', {
                world: worldId, x: location.x, y: location.y, z: location.z
            });
        }
    };
}

function __powertodiumItemStack(data) {
    return {
        typeId: data.typeId,
        amount: data.count,
        damage: data.damage,
        maxAmount: data.maxStackSize,
        maxDurability: data.maxDurability,
        getComponent: function (id) { return data.components ? data.components[id] : undefined; },
        getEnchantmentLevel: function (id) {
            return data.enchantments && data.enchantments[id] ? data.enchantments[id] : 0;
        }
    };
}

function __powertodiumStackData(stack) {
    if (!stack || typeof stack.typeId !== 'string') throw new Error('Invalid ItemStack');
    const enchantments = {};
    if (stack.enchantments) {
        for (const key of Object.keys(stack.enchantments)) enchantments[key] = stack.enchantments[key];
    }
    return {
        typeId: stack.typeId,
        count: stack.amount === undefined ? (stack.count === undefined ? 1 : stack.count) : stack.amount,
        damage: stack.damage || 0,
        enchantments: enchantments
    };
}

function __powertodiumInventory(playerId) {
    function call(method, parameters) {
        parameters.player = String(playerId);
        return __powertodiumJavaCall(method, parameters);
    }
    return {
        get size() { return call('inventory.size', {}).size; },
        getItem: function (slot) {
            const result = call('inventory.getItem', { slot: slot });
            return result.item ? __powertodiumItemStack(result.item) : null;
        },
        setItem: function (slot, stack) {
            return call('inventory.setItem', { slot: slot, stack: __powertodiumStackData(stack) }).success;
        },
        addItem: function (stack) {
            const result = call('inventory.addItem', { stack: __powertodiumStackData(stack) });
            return result.leftover ? __powertodiumItemStack(result.leftover) : null;
        },
        removeItem: function (slot) { return call('inventory.removeItem', { slot: slot }).success; },
        clear: function () { return call('inventory.clear', {}).success; }
    };
}

class ItemStack {
    constructor(typeId, amount) {
        const result = __powertodiumJavaCall('items.get', { id: String(typeId) });
        if (!result.item) throw new Error('Unknown item type: ' + typeId);
        this.typeId = result.item.typeId;
        this.amount = amount === undefined ? 1 : amount;
        this.damage = 0;
        this.enchantments = {};
        this.maxAmount = result.item.maxStackSize;
        this.maxDurability = result.item.maxDurability;
        this.components = result.item.components || {};
    }
    getComponent(id) { return this.components[id]; }
    getEnchantmentLevel(id) { return this.enchantments[id] || 0; }
}

function __powertodiumPlayer(data) {
    const id = String(data.id);
    return {
        id: id,
        name: data.name,
        typeId: data.typeId,
        get gameMode() {
            const current = __powertodiumJavaCall('players.get', { id: id }).player;
            return current ? current.gameMode : undefined;
        },
        get location() {
            const current = __powertodiumJavaCall('players.get', { id: id }).player;
            return current ? current.location : undefined;
        },
        get inventory() { return __powertodiumInventory(id); },
        teleport: function (location) {
            return __powertodiumJavaCall('player.teleport', {
                player: id, x: location.x, y: location.y, z: location.z
            }).success;
        },
        setGameMode: function (mode) {
            return __powertodiumJavaCall('player.gameMode', { player: id, gameMode: String(mode) }).success;
        },
        getComponent: function (componentId) {
            return componentId === 'minecraft:inventory' ? __powertodiumInventory(id) : null;
        },
        showForm: function (form) {
            if (!form || typeof form.__definition !== 'function') throw new Error('Invalid form');
            return __powertodiumShowForm(id, form.__definition());
        }
    };
}

function __powertodiumEntity(id) {
    function data() {
        return __powertodiumJavaCall('entities.get', { id: String(id) }).entity;
    }
    return {
        id: String(id),
        get typeId() { const value = data(); return value ? value.typeId : undefined; },
        get location() { const value = data(); return value ? value.location : undefined; },
        get health() { const value = data(); return value ? value.health : undefined; },
        get maxHealth() { const value = data(); return value ? value.maxHealth : undefined; },
        teleport: function (location) {
            return __powertodiumJavaCall('entity.teleport', {
                id: String(id), x: location.x, y: location.y, z: location.z
            }).success;
        },
        damage: function (amount) {
            return __powertodiumJavaCall('entity.damage', { id: String(id), amount: amount }).success;
        },
        heal: function (amount) {
            return __powertodiumJavaCall('entity.heal', { id: String(id), amount: amount }).success;
        },
        remove: function () {
            return __powertodiumJavaCall('entity.remove', { id: String(id) }).success;
        },
        getDynamicProperty: function (key) {
            return __powertodiumJavaCall('entity.getProperty', { id: String(id), key: String(key) }).value;
        },
        setDynamicProperty: function (key, value) {
            return __powertodiumJavaCall('entity.setProperty', {
                id: String(id), key: String(key), value: value === undefined ? null : value
            }).success;
        }
    };
}

function __powertodiumShowForm(playerId, definition) {
    return new Promise(function (resolve, reject) {
        const callback = function (response) {
            if (!response) {
                resolve(undefined);
            } else if (response.type === 'action') {
                resolve(response.selected === null ? undefined : response.selected);
            } else if (response.type === 'message') {
                resolve(response.confirmed === null ? undefined : response.confirmed);
            } else {
                resolve(response.values);
            }
        };
        const id = __powertodiumCallbackId(callback, __powertodiumOwner);
        try {
            __powertodiumJavaCall('forms.show', {
                player: String(playerId), callback: id, form: definition
            });
        } catch (error) {
            __powertodiumCallbacks.delete(id);
            reject(error);
        }
    });
}

class ActionFormData {
    constructor() {
        this._title = '';
        this._body = '';
        this._buttons = [];
    }
    title(value) { this._title = String(value); return this; }
    body(value) { this._body = String(value); return this; }
    button(text) { this._buttons.push(String(text)); return this; }
    __definition() {
        return { kind: 'action', title: this._title, content: this._body, buttons: this._buttons };
    }
    show(player) { return __powertodiumShowForm(player.id, this.__definition()); }
}

class MessageFormData {
    constructor() {
        this._title = '';
        this._content = '';
        this._yes = 'OK';
        this._no = 'Cancel';
    }
    title(value) { this._title = String(value); return this; }
    content(value) { this._content = String(value); return this; }
    button1(value) { this._yes = String(value); return this; }
    button2(value) { this._no = String(value); return this; }
    __definition() {
        return {
            kind: 'message', title: this._title, content: this._content,
            yesText: this._yes, noText: this._no
        };
    }
    show(player) { return __powertodiumShowForm(player.id, this.__definition()); }
}

class ModalFormData {
    constructor() {
        this._title = '';
        this._elements = [];
    }
    title(value) { this._title = String(value); return this; }
    textField(label, placeholder, defaultValue) {
        this._elements.push({
            type: 'text', name: 'field' + this._elements.length, label: String(label),
            placeholder: placeholder === undefined ? '' : String(placeholder),
            defaultValue: defaultValue === undefined ? '' : String(defaultValue)
        });
        return this;
    }
    dropdown(label, options, defaultIndex) {
        this._elements.push({
            type: 'dropdown', name: 'field' + this._elements.length, label: String(label),
            options: options.map(String), defaultIndex: defaultIndex || 0
        });
        return this;
    }
    slider(label, min, max, step, defaultValue) {
        this._elements.push({
            type: 'slider', name: 'field' + this._elements.length, label: String(label),
            min: Number(min), max: Number(max), step: Number(step), defaultValue: Number(defaultValue)
        });
        return this;
    }
    toggle(label, defaultValue) {
        this._elements.push({
            type: 'toggle', name: 'field' + this._elements.length,
            label: String(label), defaultValue: Boolean(defaultValue)
        });
        return this;
    }
    __definition() {
        return { kind: 'modal', title: this._title, elements: this._elements };
    }
    show(player) { return __powertodiumShowForm(player.id, this.__definition()); }
}

var __powertodiumUi = {
    ActionFormData: ActionFormData,
    MessageFormData: MessageFormData,
    ModalFormData: ModalFormData
};

var __powertodiumApi = {
    ItemStack: ItemStack,
    world: {
        getPlayers: function () {
            const players = __powertodiumJavaCall('players.list', {}).players || [];
            return players.map(__powertodiumPlayer);
        },
        getAllPlayers: function () {
            return this.getPlayers();
        },
        getPlayer: function (id) {
            const result = __powertodiumJavaCall('players.get', { id: String(id) });
            return result.player ? __powertodiumPlayer(result.player) : null;
        },
        getEntities: function () {
            const entities = __powertodiumJavaCall('entities.list', {}).entities || [];
            return entities.map(function (entity) { return __powertodiumEntity(entity.id); });
        },
        getEntity: function (id) {
            const result = __powertodiumJavaCall('entities.get', { id: String(id) });
            return result.entity ? __powertodiumEntity(id) : null;
        },
        getItemType: function (id) {
            const result = __powertodiumJavaCall('items.get', { id: String(id) });
            return result.item ? result.item : null;
        },
        getDimension: function (name) {
            const result = __powertodiumJavaCall('worlds.dimension', { dimension: name });
            return result.world ? __powertodiumDimension(result.world.id) : null;
        },
        afterEvents: __powertodiumAfterEvents
    },
    system: {
        run: function (callback, delayTicks) {
            const delay = delayTicks === undefined ? 0 : Number(delayTicks);
            if (!Number.isFinite(delay) || delay < 0) throw new Error('delayTicks must be non-negative');
            const id = __powertodiumCallbackId(callback, __powertodiumOwner);
            __powertodiumJavaCall('scheduler.schedule', {
                owner: __powertodiumOwner,
                callback: id,
                delayTicks: delay
            });
            return id;
        },
        clearRun: function (id) {
            return __powertodiumJavaCall('scheduler.cancel', { callback: String(id) }).cancelled;
        },
        afterEvents: __powertodiumAfterEvents
    }
};

globalThis.require = function (request) {
    if (request === '@minecraft/server') return __powertodiumApi;
    if (request === '@minecraft/server-ui') return __powertodiumUi;
    throw new Error('Unsupported JavaScript module: ' + request);
};

globalThis.__powertodiumLoadScript = function (name, source, path) {
    __powertodiumSetOwner(name);
    const module = { exports: {} };
    const filename = String(path);
    const dirname = filename.split('/').slice(0, -1).join('/') || '.';
    const factory = new Function('require', 'module', 'exports', '__filename', '__dirname', source);
    __powertodiumModules.set(name, module);
    try {
        factory.call(module.exports, globalThis.require, module, module.exports, filename, dirname);
    } catch (error) {
        __powertodiumModules.delete(name);
        throw error;
    }
    return true;
};

globalThis.__powertodiumUnloadScript = function (name) {
    for (const [id, entry] of __powertodiumListeners) {
        if (entry.owner === name) __powertodiumListeners.delete(id);
    }
    for (const [id, entry] of __powertodiumCallbacks) {
        if (entry.owner === name) __powertodiumCallbacks.delete(id);
    }
    __powertodiumModules.delete(name);
    if (__powertodiumOwner === name) __powertodiumOwner = 'server';
    return true;
};

globalThis.__powertodiumDispatchEvent = function (event, data) {
    const results = [];
    for (const entry of Array.from(__powertodiumListeners.values())) {
        if (entry.event === event) {
            results.push(__powertodiumRunCallback(entry.callback, JSON.stringify([data])));
        }
    }
    return JSON.stringify({ results: results });
};

globalThis.__powertodiumShutdown = function () {
    __powertodiumCallbacks.clear();
    __powertodiumListeners.clear();
    __powertodiumModules.clear();
    __powertodiumOwner = 'server';
    __powertodiumResetOutput();
    return true;
};

true;
