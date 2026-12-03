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
    // Inside the connect section, which stays visible on narrow windows (the QR card does not).
    const connect = index.slice(index.indexOf('<section id="connect-device"'));
    const section = connect.slice(0, connect.indexOf('</section>'));
    const form = section.slice(section.indexOf('<form id="sign-out-others"'));
    assert.match(form, /^<form id="sign-out-others" th:if="\$\{localOwner\}" action="\/owner\/sign-out-others"/);
    assert.match(form, /name="_csrf"/);
    assert.equal(index.split('/owner/sign-out-others').length, 2);
});
