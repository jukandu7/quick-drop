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

function hostCard(index) {
    const start = index.indexOf('<section id="quick-connect" th:if="${localOwner}"');
    assert.ok(start >= 0, 'the Connect your phone card is host-only');
    return index.slice(start, index.indexOf('</section>', start));
}

test('only the host dashboard shows the sign-out-other-devices button', () => {
    const index = fs.readFileSync(path.join(templates, 'index.html'), 'utf8');
    const card = hostCard(index);
    assert.match(card, /<form id="sign-out-others" action="\/owner\/sign-out-others"/);
    assert.match(card, /name="_csrf"/);
    assert.equal(index.split('/owner/sign-out-others').length, 2);
});

test('the host gets one connect card, not a second address and QR code', () => {
    const index = fs.readFileSync(path.join(templates, 'index.html'), 'utf8');
    const card = hostCard(index);
    assert.match(card, /id="copy-quick-address"/);
    const panelStart = index.indexOf('<th:block th:unless="${localOwner}">');
    assert.ok(panelStart > index.indexOf(card), 'the device panel follows the host card');
    const panel = index.slice(panelStart, index.indexOf('</th:block>', panelStart));
    for (const id of ['connect-device-toggle', 'connect-device', 'owner-address', 'owner-qr', 'copy-owner-link'])
        assert.match(panel, new RegExp('id="' + id + '"'), id + ' is only for signed-in devices');
    const css = fs.readFileSync(path.resolve(templates, '../static/css/theme.css'), 'utf8');
    assert.doesNotMatch(css, /#quick-connect \{ display: none; \}/, 'narrow host windows keep the card');
});
