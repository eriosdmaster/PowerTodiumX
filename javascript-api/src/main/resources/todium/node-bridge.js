'use strict';

const fs = require('fs');
const Module = require('module');
const originalLoad = Module._load;
const callbacks = new Map();
const listeners = new Map();
let currentOwner = 'server';
let nextCallback = 1;
let nextJavaCall = 1;
let inputBuffer = Buffer.alloc(0);

function readLine() {
    while (true) {
        const newline = inputBuffer.indexOf(10);
        if (newline >= 0) {
            const line = inputBuffer.subarray(0, newline).toString('utf8');
            inputBuffer = inputBuffer.subarray(newline + 1);
            return line;
        }
        const chunk = Buffer.alloc(8192);
        const count = fs.readSync(0, chunk, 0, chunk.length, null);
        if (count === 0) return null;
        inputBuffer = Buffer.concat([inputBuffer, chunk.subarray(0, count)]);
    }
}

function writeError(...values) {
    process.stderr.write(values.map(value => typeof value === 'string' ? value : JSON.stringify(value)).join(' ') + '\n');
}
console.log = writeError;
console.info = writeError;
console.warn = writeError;
console.error = writeError;

function respond(id, ok, result, error) {
    const message = { id, ok };
    if (ok) message.result = result;
    else message.error = error;
    process.stdout.write(JSON.stringify(message) + '\n');
}

function javaCall(method, params) {
    const id = nextJavaCall++;
    process.stdout.write(JSON.stringify({ javaCall: { id, method, params: params || {} } }) + '\n');
    const line = readLine();
    if (line === null) throw new Error('JavaScript bridge closed');
    const response = JSON.parse(line);
    if (response.id !== id) throw new Error('Invalid JavaScript bridge response');
    if (!response.ok) throw new Error(response.error || 'Java bridge call failed');
    return response.result;
}

function callbackId(callback, owner) {
    const id = 'callback-' + nextCallback++;
    callbacks.set(id, { callback, owner });
    return id;
}

function runCallback(id, args) {
    const entry = callbacks.get(id);
    if (!entry) throw new Error('Unknown JavaScript callback: ' + id);
    const previous = currentOwner;
    currentOwner = entry.owner;
    try {
        return entry.callback(...args);
    } finally {
        currentOwner = previous;
    }
}

function eventSource(name) {
    return {
        subscribe(callback) {
            const id = callbackId(callback, currentOwner);
            listeners.set(id, { event: name, callback: id, owner: currentOwner });
            javaCall('events.listen', { owner: currentOwner, event: name, callback: id });
            return id;
        }
    };
}

const afterEvents = new Proxy({}, { get: (_, name) => eventSource(name) });

function dimension(worldId) {
    return {
        getBlock(location) {
            return javaCall('world.getBlock', { world: worldId, x: location.x, y: location.y, z: location.z });
        },
        setBlock(location, block) {
            return javaCall('world.setBlock', {
                world: worldId, x: location.x, y: location.y, z: location.z,
                typeId: block.typeId, states: block.states || {}, properties: block.properties || {}
            });
        },
        getTime() {
            return javaCall('world.getTime', { world: worldId });
        },
        setTime(time) {
            return javaCall('world.setTime', { world: worldId, time });
        }
    };
}

const api = {
    world: {
        getPlayers() {
            return javaCall('players.list', {}).players;
        },
        getAllPlayers() {
            return this.getPlayers();
        },
        getDimension(name) {
            const result = javaCall('worlds.dimension', { dimension: name });
            return result.world ? dimension(result.world.id) : null;
        },
        afterEvents
    },
    system: {
        run(callback) {
            const id = callbackId(callback, currentOwner);
            javaCall('scheduler.schedule', { owner: currentOwner, callback: id, delayTicks: 0 });
            return id;
        },
        afterEvents
    }
};

Module._load = function (request, parent, isMain) {
    if (request === '@minecraft/server') return api;
    return originalLoad.call(this, request, parent, isMain);
};

function handle(request) {
    const params = request.params || {};
    switch (request.action) {
        case 'ping':
            return { node: process.version, namespace: '@minecraft/server' };
        case 'loadScript':
            currentOwner = params.name;
            require(params.path);
            return { name: params.name };
        case 'unloadScript': {
            delete require.cache[require.resolve(params.path)];
            for (const [id, entry] of listeners) {
                if (entry.owner === params.name) listeners.delete(id);
            }
            for (const [id, entry] of callbacks) {
                if (entry.owner === params.name) callbacks.delete(id);
            }
            return { name: params.name };
        }
        case 'event.dispatch': {
            const results = [];
            for (const entry of [...listeners.values()]) {
                if (entry.event === params.event) results.push(runCallback(entry.callback, [params.data]));
            }
            return { results };
        }
        case 'task.run':
            runCallback(params.callback, []);
            return { executed: true };
        case 'shutdown':
            callbacks.clear();
            listeners.clear();
            return { stopped: true };
        default:
            throw new Error('Unknown JavaScript action: ' + request.action);
    }
}

let line;
while ((line = readLine()) !== null) {
    const request = JSON.parse(line);
    try {
        respond(request.id, true, handle(request));
    } catch (error) {
        respond(request.id, false, null, error.message);
    }
}
