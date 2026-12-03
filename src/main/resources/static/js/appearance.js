// Live preview on the appearance page: the page changes before you save.
(function () {
    const form = document.querySelector('form[action="/owner/appearance"]');
    if (!form) return;
    const brand = document.querySelector('.settings-header .brand');

    form.addEventListener('change', event => {
        if (event.target.name === 'accent') document.body.dataset.accent = event.target.value;
    });

    form.addEventListener('input', event => {
        if (event.target.name !== 'name' || !brand) return;
        let host = brand.querySelector('.brand-host');
        const name = event.target.value.replace(/\s+/g, ' ').trim();
        if (!name) {
            if (host) host.remove();
            return;
        }
        if (!host) {
            host = document.createElement('span');
            host.className = 'brand-host';
            brand.appendChild(host);
        }
        host.textContent = name;
    });
})();
