// Small visual enhancements. Forms, payments and permissions stay on the server.
(() => {
    'use strict';
    const motionPreference = window.matchMedia('(prefers-reduced-motion: reduce)');

    // Keep the native, keyboard-accessible mobile menu and add closing behaviour.
    document.querySelectorAll('.mobile-menu').forEach(menu => {
        menu.querySelectorAll('a').forEach(link => link.addEventListener('click', () => {
            menu.open = false;
        }));
        menu.addEventListener('keydown', event => {
            if (event.key === 'Escape' && menu.open) {
                menu.open = false;
                menu.querySelector('summary').focus();
            }
        });
        document.addEventListener('click', event => {
            if (menu.open && !menu.contains(event.target)) menu.open = false;
        });
    });

    // Give each button a brief ripple without cancelling clicks or changing form values.
    document.addEventListener('click', event => {
        const button = event.target.closest?.('.button');
        if (!button || button.disabled || motionPreference.matches) return;
        const bounds = button.getBoundingClientRect();
        const ripple = document.createElement('span');
        ripple.className = 'button-ripple';
        ripple.setAttribute('aria-hidden', 'true');
        ripple.style.left = (event.detail === 0 ? bounds.width / 2 : event.clientX - bounds.left) + 'px';
        ripple.style.top = (event.detail === 0 ? bounds.height / 2 : event.clientY - bounds.top) + 'px';
        button.append(ripple);
        window.setTimeout(() => ripple.remove(), 600);
    });

    // Follow the browser's normal anchor navigation and show the selected category.
    const categoryLinks = document.querySelectorAll('.category-nav a');
    function updateCategory() {
        categoryLinks.forEach(link => {
            if (link.hash === window.location.hash && link.hash) {
                link.setAttribute('aria-current', 'location');
            } else {
                link.removeAttribute('aria-current');
            }
        });
    }
    updateCategory();
    window.addEventListener('hashchange', updateCategory);

    // Reveal only content below the first screen; content is visible without JavaScript.
    const pending = new Set();
    let observer;
    function reveal(element) {
        element.classList.remove('motion-pending');
        pending.delete(element);
        observer?.unobserve(element);
    }
    function finishReveals() {
        pending.forEach(reveal);
        observer?.disconnect();
    }
    if (!motionPreference.matches && 'IntersectionObserver' in window) {
        try {
            observer = new window.IntersectionObserver(entries => {
                entries.forEach(entry => {
                    if (entry.isIntersecting) reveal(entry.target);
                });
            }, { threshold: 0.05, rootMargin: '0px 0px -24px 0px' });
            const targets = document.querySelectorAll(
                '.section-heading, .category-tile, .studio-images, .studio-copy, ' +
                '.steps-grid > li, .team-grid > article, .visit-panel > div, ' +
                '.category-heading, .service-grid > .service-card, .booking-information'
            );
            targets.forEach((element, index) => {
                const bounds = element.getBoundingClientRect();
                if (bounds.height === 0 || bounds.top < window.innerHeight * 0.9) return;
                element.style.setProperty('--reveal-delay', (index % 3) * 65 + 'ms');
                element.classList.add('motion-ready', 'motion-pending');
                pending.add(element);
                observer.observe(element);
            });
        } catch {
            finishReveals();
        }
    }
    // Tabbing to a card must make it visible immediately.
    document.addEventListener('focusin', event => {
        const element = event.target.closest?.('.motion-pending');
        if (element) reveal(element);
    });
    motionPreference.addEventListener?.('change', event => {
        if (event.matches) finishReveals();
    });

    // A real button, available only after scrolling, also works with a keyboard.
    const topButton = document.createElement('button');
    topButton.type = 'button';
    topButton.className = 'back-to-top';
    topButton.textContent = '↑';
    topButton.setAttribute('aria-label', 'Back to top');
    topButton.hidden = true;
    document.body.append(topButton);
    const updateTopButton = () => { topButton.hidden = window.scrollY < 600; };
    window.addEventListener('scroll', updateTopButton, { passive: true });
    updateTopButton();
    topButton.addEventListener('click', () => {
        window.scrollTo({ top: 0, behavior: motionPreference.matches ? 'auto' : 'smooth' });
        document.querySelector('.site-header .brand')?.focus({ preventScroll: true });
    });
})();