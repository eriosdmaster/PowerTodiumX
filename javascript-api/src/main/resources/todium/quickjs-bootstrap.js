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

function __powertodiumRunCallback(id, argsJson) {
    const entry = __powertodiumCallbacks.get(id);
    if (!entry) throw new Error('Unknown JavaScript callback: ' + id);
    const args = JSON.parse(argsJson || '[]');
    if (!Array.isArray(args)) throw new Error('JavaScript callback arguments must be an array');
    const previous = __powertodiumOwner;
    __powertodiumOwner = entry.owner;
    try {
        return entry.callback.apply(undefined, args);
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
        getTime: function () {
            return __powertodiumJavaCall('world.getTime', { world: worldId });
        },
        setTime: function (time) {
            return __powertodiumJavaCall('world.setTime', { world: worldId, time: time });
        }
    };
}

var __powertodiumApi = {
    world: {
        getPlayers: function () {
            return __powertodiumJavaCall('players.list', {}).players || [];
        },
        getAllPlayers: function () {
            return this.getPlayers();
        },
        getDimension: function (name) {
            const result = __powertodiumJavaCall('worlds.dimension', { dimension: name });
            return result.world ? __powertodiumDimension(result.world.id) : null;
        },
        afterEvents: __powertodiumAfterEvents
    },
    system: {
        run: function (callback) {
            const id = __powertodiumCallbackId(callback, __powertodiumOwner);
            __powertodiumJavaCall('scheduler.schedule', {
                owner: __powertodiumOwner,
                callback: id,
                delayTicks: 0
            });
            return id;
        },
        afterEvents: __powertodiumAfterEvents
    }
};

globalThis.require = function (request) {
    if (request === '@minecraft/server') return __powertodiumApi;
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
