/* ==========================================================================
   Skylink Floating Bottom Dock — Replaceable Middle Slots (Pin-to-Dock)
   - Always keeps EXACTLY 5 dock slots: Home | [Slot 1] [Slot 2] [Slot 3] | More
   - Default middle slots (EXIF/RTV/Sheets or Tools/HR/Sheets) are replaced
     by up to 3 user-pinned items stored in localStorage (`sl_dock_pins_<user>`).
   - Security invariant: a pinned item renders ONLY if a matching
     server-rendered `.sl-dock-tile[href="..."]` exists in the DOM.
   ========================================================================== */
(function () {
    'use strict';

    const MAX_PINS = 3;

    function initDockPins() {
        const dock = document.querySelector('.sl-bottom-dock');
        if (!dock) return;

        const user = (dock.getAttribute('data-dock-user') || 'anon').trim();
        const storageKey = 'sl_dock_pins_' + user;
        const slots = Array.from(dock.querySelectorAll('#slCustomSlots > .sl-dock-slot'));
        if (slots.length === 0) return;

        // Snapshot default HTML nodes inside each slot so Reset restores them cleanly
        const defaultSlotElements = slots.map(slot => slot);
        const parentContainer = document.getElementById('slCustomSlots');
        const replacedGroupsContainer = document.getElementById('slReplacedGroups');

        // Track original group parent inside dropdown slots so replaced dropdown groups
        // (Tools, HR, Sheets) automatically stay accessible inside "More"!
        const slotGroupSnapshots = defaultSlotElements.map(slot => {
            const menu = slot.querySelector('.sl-dock-menu');
            if (!menu) return null;
            const groups = Array.from(menu.querySelectorAll(':scope > .sl-dock-group'));
            return { menu, groups };
        });

        // Index all server-authorized tiles currently present in the DOM
        const tileByHref = new Map();
        dock.querySelectorAll('.sl-dock-tile[href]').forEach(tile => {
            const href = tile.getAttribute('href');
            if (!href) return;
            if (!tileByHref.has(href)) tileByHref.set(href, []);
            tileByHref.get(href).push(tile);
        });

        function readPins() {
            try {
                const raw = localStorage.getItem(storageKey);
                const parsed = raw ? JSON.parse(raw) : [];
                if (!Array.isArray(parsed)) return [];
                const seen = new Set();
                return parsed.filter(href => {
                    if (typeof href !== 'string' || !tileByHref.has(href) || seen.has(href)) return false;
                    seen.add(href);
                    return true;
                }).slice(0, MAX_PINS);
            } catch (_) {
                return [];
            }
        }

        function writePins(pins) {
            try {
                localStorage.setItem(storageKey, JSON.stringify(pins));
            } catch (_) {
                // Ignore storage quota/privacy mode errors
            }
        }

        // Small inline hint banner inside the active popover (used when hitting MAX_PINS)
        let hintTimer = null;
        function showHint(menuEl, msg) {
            if (!menuEl) return;
            let hint = menuEl.querySelector('.sl-pin-hint');
            if (!hint) {
                hint = document.createElement('div');
                hint.className = 'sl-pin-hint';
                menuEl.prepend(hint);
            }
            hint.textContent = msg;
            hint.classList.add('is-visible');
            clearTimeout(hintTimer);
            hintTimer = setTimeout(() => hint.classList.remove('is-visible'), 2200);
        }

        // Add Reset link header inside the "More" popover when pins exist
        const moreMenu = dock.querySelector('.sl-dock-menu--more');
        if (moreMenu) {
            const resetBar = document.createElement('div');
            resetBar.className = 'sl-pin-reset-bar';
            resetBar.innerHTML =
                '<span class="sl-pin-reset-info"><i class="fas fa-thumbtack"></i> <span id="slPinCount">0</span>/' + MAX_PINS + ' slots pinned</span>' +
                '<button type="button" class="sl-pin-reset-btn">Reset default</button>';
            moreMenu.prepend(resetBar);
            resetBar.querySelector('.sl-pin-reset-btn').addEventListener('click', function (e) {
                e.preventDefault();
                e.stopPropagation();
                writePins([]);
                render();
            });
        }

        // Inject subtle pin toggle button onto every tile
        tileByHref.forEach((tiles, href) => {
            tiles.forEach(tile => {
                if (tile.querySelector('.sl-pin-btn')) return;
                const pinBtn = document.createElement('button');
                pinBtn.type = 'button';
                pinBtn.className = 'sl-pin-btn';
                pinBtn.setAttribute('aria-label', 'Pin to dock');
                pinBtn.title = 'Pin to dock';
                pinBtn.innerHTML = '<i class="fas fa-thumbtack"></i>';
                pinBtn.addEventListener('click', function (e) {
                    e.preventDefault();
                    e.stopPropagation();
                    const pins = readPins();
                    const idx = pins.indexOf(href);
                    if (idx !== -1) {
                        pins.splice(idx, 1);
                        writePins(pins);
                        render();
                    } else if (pins.length >= MAX_PINS) {
                        showHint(tile.closest('.sl-dock-menu'), 'All ' + MAX_PINS + ' slots full — unpin one first.');
                    } else {
                        pins.push(href);
                        writePins(pins);
                        render();
                    }
                });
                tile.appendChild(pinBtn);
            });
        });

        function buildPinnedItem(href) {
            const sourceTile = tileByHref.get(href)[0];
            const iconEl = sourceTile.querySelector('i');
            const labelEl = sourceTile.querySelector('span');
            const currentPath = window.location.pathname + window.location.search;

            const a = document.createElement('a');
            a.href = href;
            a.className = 'sl-dock-item sl-dock-slot sl-dock-item--pinned';
            a.title = labelEl ? labelEl.textContent.trim() : href;

            const isActive =
                sourceTile.classList.contains('sl-dock-tile--active') ||
                window.location.pathname === href ||
                currentPath === href;
            if (isActive) a.classList.add('sl-dock-item--active');

            const i = document.createElement('i');
            i.className = iconEl ? iconEl.className : 'fas fa-link';
            const span = document.createElement('span');
            span.textContent = labelEl ? labelEl.textContent.trim() : 'Pinned';

            // Direct unpin "×" button right on the dock pill
            const unpinBtn = document.createElement('button');
            unpinBtn.type = 'button';
            unpinBtn.className = 'sl-dock-unpin-btn';
            unpinBtn.title = 'Unpin from dock';
            unpinBtn.setAttribute('aria-label', 'Unpin ' + span.textContent + ' from dock');
            unpinBtn.innerHTML = '<i class="fas fa-times"></i>';
            unpinBtn.addEventListener('click', function (e) {
                e.preventDefault();
                e.stopPropagation();
                const pins = readPins();
                const idx = pins.indexOf(href);
                if (idx !== -1) {
                    pins.splice(idx, 1);
                    writePins(pins);
                    render();
                }
            });

            a.appendChild(i);
            a.appendChild(span);
            a.appendChild(unpinBtn);
            return a;
        }

        function render() {
            const pins = readPins();

            // Update tile pin button states
            tileByHref.forEach((tiles, href) => {
                const isPinned = pins.indexOf(href) !== -1;
                tiles.forEach(tile => {
                    tile.classList.toggle('sl-dock-tile--pinned', isPinned);
                    const btn = tile.querySelector('.sl-pin-btn');
                    if (btn) {
                        btn.title = isPinned ? 'Unpin from dock' : 'Pin to dock';
                        btn.setAttribute('aria-label', btn.title);
                        btn.setAttribute('aria-pressed', String(isPinned));
                    }
                });
            });

            // Update reset bar visibility & count
            if (moreMenu) {
                const bar = moreMenu.querySelector('.sl-pin-reset-bar');
                const countEl = moreMenu.querySelector('#slPinCount');
                if (countEl) countEl.textContent = String(pins.length);
                if (bar) bar.classList.toggle('is-visible', pins.length > 0);
            }

            // Replace the 3 middle slots cleanly: pin[i] replaces defaultSlot[i]
            // AND move any replaced dropdown's groups (Tools/HR/Sheets) into "More"
            // so ZERO authorized links ever become unreachable!
            parentContainer.innerHTML = '';
            if (replacedGroupsContainer) replacedGroupsContainer.innerHTML = '';

            for (let i = 0; i < defaultSlotElements.length; i++) {
                const snap = slotGroupSnapshots[i];
                if (i < pins.length) {
                    parentContainer.appendChild(buildPinnedItem(pins[i]));
                    if (snap && replacedGroupsContainer) {
                        snap.groups.forEach(groupEl => {
                            replacedGroupsContainer.appendChild(groupEl);
                        });
                    }
                } else {
                    if (snap) {
                        snap.groups.forEach(groupEl => {
                            snap.menu.appendChild(groupEl);
                        });
                    }
                    parentContainer.appendChild(defaultSlotElements[i]);
                }
            }
        }

        render();
    }

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', initDockPins);
    } else {
        initDockPins();
    }
})();
