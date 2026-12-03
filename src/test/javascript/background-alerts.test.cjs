const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const source = fs.readFileSync(path.resolve(__dirname, '../../main/resources/static/js/dashboard-files.js'), 'utf8');

function load({hidden, permission}) {
    const shown = [];
    const system = [];
    const document = {hidden, title: 'Quick Drop'};
    class Notification {
        constructor(title, options) { system.push([title, options.body]); }
    }
    Notification.permission = permission;
    const window = {Notification};
    const context = vm.createContext({document, window, Notification, setTimeout() {}, clearTimeout() {}});
    vm.runInContext(source, context);
    context.showNotification = message => shown.push(message);
    return {context, document, shown, system};
}

test('alerts in a background tab add a title count and a desktop notification', () => {
    const {context, document, shown, system} = load({hidden: true, permission: 'granted'});
    context.alertUser('An iPhone signed in to Quick Drop.');
    context.alertUser('Received "photo.jpg".');
    assert.equal(shown.length, 2);
    assert.equal(document.title, '(2) Quick Drop');
    assert.deepEqual(system[0], ['Quick Drop', 'An iPhone signed in to Quick Drop.']);
    document.hidden = false;
    context.clearUnseenAlerts();
    assert.equal(document.title, 'Quick Drop');
});

test('a visible tab only shows the in-page message', () => {
    const {context, document, shown, system} = load({hidden: false, permission: 'granted'});
    context.alertUser('Received "photo.jpg".');
    assert.equal(shown.length, 1);
    assert.equal(document.title, 'Quick Drop');
    assert.equal(system.length, 0);
});

test('without permission the title count still works', () => {
    const {context, document, system} = load({hidden: true, permission: 'default'});
    context.alertUser('Received "a.txt".');
    assert.equal(document.title, '(1) Quick Drop');
    assert.equal(system.length, 0);
});
