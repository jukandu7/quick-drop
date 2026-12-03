const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const js = path.resolve(__dirname, '../../main/resources/static/js');
const templates = path.resolve(__dirname, '../../main/resources/templates');

test('a device signing in swaps the one-time pairing code right away', () => {
    const dashboard = fs.readFileSync(path.join(js, 'dashboard.js'), 'utf8');
    const handler = dashboard.slice(dashboard.indexOf('"device-connected"'));
    const body = handler.slice(0, handler.indexOf('});'));
    assert.match(body, /pairingLink = null/);
    assert.match(body, /refreshPairing\(\)/);
});

test('only the host dashboard shows the sign-out-other-devices button', () => {
    const index = fs.readFileSync(path.join(templates, 'index.html'), 'utf8');
    const hostOnly = index.slice(index.indexOf('<section id="quick-connect" th:if="${localOwner}"'));
    const section = hostOnly.slice(0, hostOnly.indexOf('</section>'));
    assert.match(section, /action="\/owner\/sign-out-others"/);
    assert.match(section, /name="_csrf"/);
    assert.equal(index.split('/owner/sign-out-others').length, 2);
});
