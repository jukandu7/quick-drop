const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const source = fs.readFileSync(path.resolve(__dirname, '../../main/resources/static/js/dashboard-text.js'), 'utf8');

function node(kind, extra = {}) {
    return {kind, children: [], dataset: {}, appendChild(child) { this.children.push(child); return child; },
        append(...nodes) { this.children.push(...nodes); }, addEventListener() {}, ...extra};
}
function load() {
    const list = node('ul', {replaceChildren(...items) { this.children = items; }});
    const document = {
        getElementById: id => id === 'text-list' ? list : null,
        createDocumentFragment: () => node('fragment'),
        createTextNode: text => ({kind: 'text', textContent: text}),
        createElement: tag => node(tag)
    };
    const context = vm.createContext({document});
    vm.runInContext(source, context);
    return {context, list};
}

test('links become safe anchors and everything else stays plain text', () => {
    const {context} = load();
    const fragment = context.linkifiedText('See https://example.com/a?b=1. <img src=x onerror=alert(1)> javascript:alert(1)');
    const [before, link, after] = fragment.children;
    assert.equal(before.kind, 'text');
    assert.equal(before.textContent, 'See ');
    assert.equal(link.kind, 'a');
    assert.equal(link.href, 'https://example.com/a?b=1');
    assert.equal(link.rel, 'noopener noreferrer');
    assert.equal(link.target, '_blank');
    assert.equal(after.kind, 'text');
    assert.match(after.textContent, /<img src=x onerror=alert\(1\)> javascript:alert\(1\)/);
    assert.equal(fragment.children.length, 3);
});

test('rendered clips put the text in text nodes, not markup', () => {
    const {context, list} = load();
    context.renderClips([{id: '1', text: '<b>hi</b>', createdLabel: 'Sent Dec 3 at 1:45 AM'}]);
    assert.equal(list.hidden, false);
    const [item] = list.children;
    assert.equal(item.dataset.clipId, '1');
    const [body, meta] = item.children;
    // A browser unpacks the fragment into the paragraph; this stand-in keeps it wrapped.
    const [content] = body.children[0].children;
    assert.equal(content.kind, 'text');
    assert.equal(content.textContent, '<b>hi</b>');
    assert.equal(meta.children[0].textContent, 'Sent Dec 3 at 1:45 AM');
    context.renderClips([]);
    assert.equal(list.hidden, true);
});

test('Enter sends with a mouse or trackpad, but adds a line on touch-only screens', () => {
    const {context} = load();
    const enter = {key: 'Enter', shiftKey: false, isComposing: false};
    context.window = {matchMedia: query => ({matches: query === '(any-pointer: fine)'})};
    assert.equal(context.enterSends(enter), true);
    assert.equal(context.enterSends({...enter, shiftKey: true}), false);
    assert.equal(context.enterSends({...enter, isComposing: true}), false);
    context.window = {matchMedia: () => ({matches: false})};
    assert.equal(context.enterSends(enter), false);
});
