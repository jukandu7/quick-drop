const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const root = path.resolve(__dirname, '../../main/resources');
const source = fs.readFileSync(path.join(root, 'static/js/dashboard-history.js'), 'utf8');

function node(kind, extra = {}) {
    return {kind, children: [], dataset: {}, attributes: {}, hidden: false,
        setAttribute(name, value) { this.attributes[name] = value; },
        append(...nodes) { this.children.push(...nodes); },
        replaceChildren(...nodes) { this.children = nodes; },
        addEventListener(type, handler) { (this.listeners ||= {})[type] = handler; }, ...extra};
}

function load({open = false, stored = null, response = []} = {}) {
    const elements = {
        'history-details': node('details', {open}),
        'history-list': node('ol'),
        'history-status': node('p'),
        'history-clear': node('button'),
        'csrf-token': {content: 'token-1'}
    };
    const requests = [];
    const storage = {};
    const context = vm.createContext({
        document: {getElementById: id => elements[id] || null, createElement: tag => node(tag)},
        window: {
            localStorage: {getItem: key => key in storage ? storage[key] : stored, setItem: (k, v) => { storage[k] = v; }},
            confirm: () => true
        },
        fetch: (url, options = {}) => {
            requests.push({url, options});
            return Promise.resolve({ok: true, json: () => Promise.resolve(response)});
        },
        String
    });
    vm.runInContext(source, context);
    return {context, elements, requests, storage};
}

test('entries render as text, never markup', () => {
    const {context, elements} = load();
    context.renderHistory([{kind: 'uploaded', title: '<img src=x onerror=alert(1)>.png',
        detail: 'Uploaded from an iPhone · 2 MB', at: '2026-12-03T17:00:00Z', atLabel: 'Dec 3 at 1:00 PM'}]);
    const [item] = elements['history-list'].children;
    assert.equal(item.dataset.kind, 'uploaded');
    const [icon, body, time] = item.children;
    assert.equal(icon.textContent, '↑');
    assert.equal(body.children[0].textContent, '<img src=x onerror=alert(1)>.png');
    assert.equal(body.children[1].textContent, 'Uploaded from an iPhone · 2 MB');
    assert.equal(time.attributes.datetime, '2026-12-03T17:00:00Z');
    assert.equal(elements['history-list'].hidden, false);
    assert.equal(elements['history-clear'].hidden, false);
});

test('an empty history says what will appear and hides the clear button', () => {
    const {context, elements} = load();
    context.renderHistory([]);
    assert.match(elements['history-status'].textContent, /Nothing yet/);
    assert.equal(elements['history-clear'].hidden, true);
    assert.equal(elements['history-list'].hidden, true);
});

test('history loads only while the panel is open and remembers that choice', async () => {
    const closed = load({open: false});
    await closed.context.loadHistory();
    assert.equal(closed.requests.length, 0);

    const reopened = load({stored: 'true'});
    assert.equal(reopened.elements['history-details'].open, true);
    await reopened.context.loadHistory();
    assert.ok(reopened.requests.some(request => request.url === '/api/history'));

    closed.elements['history-details'].open = true;
    closed.elements['history-details'].listeners.toggle();
    assert.equal(closed.storage['quickdrop.history-open'], 'true');
});

test('clearing sends the CSRF token', async () => {
    const {context, requests} = load();
    context.clearHistory();
    await new Promise(resolve => setImmediate(resolve));
    const clear = requests.find(request => request.options.method === 'DELETE');
    assert.equal(clear.url, '/api/history');
    assert.equal(clear.options.headers['X-CSRF-Token'], 'token-1');
});

test('the dashboard reloads history when the server reports a change', () => {
    const dashboard = fs.readFileSync(path.join(root, 'static/js/dashboard.js'), 'utf8');
    assert.match(dashboard, /addEventListener\("history-changed", loadHistory\)/);
    const index = fs.readFileSync(path.join(root, 'templates/index.html'), 'utf8');
    assert.ok(index.indexOf('dashboard-history.js') < index.indexOf('dashboard.js"'));
});
