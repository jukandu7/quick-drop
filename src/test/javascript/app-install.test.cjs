const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const root = path.resolve(__dirname, '../../main/resources');

test('the app manifest is valid and every icon it lists exists and is public', () => {
    const manifest = JSON.parse(fs.readFileSync(path.join(root, 'static/manifest.json'), 'utf8'));
    assert.equal(manifest.start_url, '/');
    assert.equal(manifest.display, 'standalone');
    assert.ok(manifest.icons.some(icon => icon.sizes === '512x512' && icon.purpose === 'maskable'));
    const filter = fs.readFileSync(path.join(root, '../java/com/example/quickdrop/controller/OwnerAccessFilter.java'), 'utf8');
    for (const icon of manifest.icons) {
        assert.ok(fs.existsSync(path.join(root, 'static', icon.src)), icon.src + ' exists');
        assert.ok(filter.includes('"' + icon.src + '"'), icon.src + ' is reachable before sign-in');
    }
    const head = fs.readFileSync(path.join(root, 'templates/fragments/app-head.html'), 'utf8');
    for (const [, href] of head.matchAll(/href="([^"]+)"/g)) {
        assert.ok(fs.existsSync(path.join(root, 'static', href)), href + ' exists');
        assert.ok(filter.includes('"' + href + '"'), href + ' is reachable before sign-in');
    }
});

test('owner pages include the install tags and the guest upload page does not', () => {
    for (const page of ['index', 'owner-login', 'owner-setup', 'pair', 'network-settings']) {
        const html = fs.readFileSync(path.join(root, 'templates', page + '.html'), 'utf8');
        assert.match(html, /fragments\/app-head :: tags/, page);
    }
    const guest = fs.readFileSync(path.join(root, 'templates/receive.html'), 'utf8');
    assert.doesNotMatch(guest, /app-head/);
});
