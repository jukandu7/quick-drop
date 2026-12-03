const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const templates = path.resolve(__dirname, '../../main/resources/templates');

// With a no-referrer policy, browsers send "Origin: null" on form posts,
// and the CSRF filter rejects them. Pages with forms keep the server's same-origin policy.
test('pages with forms do not override the referrer policy', () => {
    for (const name of fs.readdirSync(templates).filter(file => file.endsWith('.html'))) {
        const html = fs.readFileSync(path.join(templates, name), 'utf8');
        if (!/<form/i.test(html)) continue;
        assert.doesNotMatch(html, /name="referrer"/i, name);
    }
});
