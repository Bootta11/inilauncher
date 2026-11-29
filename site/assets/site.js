// Inilauncher website: theme switch, the live phone in the hero, the feature tour and the scroll reveals.
// Motion only runs while <html> has .anim (set in the layout's <head> unless the visitor asked for reduced motion),
// so with reduced motion everything is shown at once and nothing plays by itself.
(function () {
  var root = document.documentElement;
  var reduce = window.matchMedia('(prefers-reduced-motion: reduce)');
  function motionOn() { return !reduce.matches; }
  function sleep(ms) { return new Promise(function (r) { setTimeout(r, ms); }); }
  function $(id) { return document.getElementById(id); }

  /* ---------- theme switch: Auto (follows the device) → Dark → Light, remembered in this browser ---------- */
  var btn = document.querySelector('.theme-toggle');
  if (btn) {
    var order = ['auto', 'dark', 'light'], names = { auto: 'Auto', dark: 'Dark', light: 'Light' };
    var current = function () { return root.dataset.theme || 'auto'; };
    var showTheme = function () { var c = current(); btn.textContent = names[c]; btn.setAttribute('aria-label', 'Theme: ' + names[c] + '. Change theme'); };
    btn.addEventListener('click', function () {
      var next = order[(order.indexOf(current()) + 1) % order.length];
      if (motionOn()) { root.classList.add('theming'); setTimeout(function () { root.classList.remove('theming'); }, 520); }
      if (next === 'auto') delete root.dataset.theme; else root.dataset.theme = next;
      try { if (next === 'auto') localStorage.removeItem('theme'); else localStorage.setItem('theme', next); } catch (e) {}
      showTheme();
    });
    showTheme();
  }

  /* ---------- the live phone ---------- */
  if ($('screen')) {
    var tick = function () {
      if (!$('clock')) return;
      var d = new Date(), h = d.getHours() % 12 || 12;
      $('clock').textContent = h + ':' + String(d.getMinutes()).padStart(2, '0');
      $('date').textContent = d.toLocaleDateString('en-GB', { weekday: 'short' }) + ', ' + d.getDate() + ' ' +
        d.toLocaleDateString('en-GB', { month: 'short' }) + ', 100%';
    };
    tick(); setInterval(tick, 10000);

    var ALL = ['Widgets ›', 'Tools ›', 'Calendar', 'Camera', 'Chrome', 'Clock', 'Contacts', 'Drive', 'Files', 'Gmail'];
    var DOTS = { Calendar: 'CL', Camera: 'CM', Chrome: 'CM', Clock: 'CC', Contacts: 'CN', Drive: 'DV', Files: 'FL', Gmail: 'GL' };
    var show = function (el, on, dy) {
      el.style.opacity = on ? 1 : 0;
      el.style.visibility = on ? 'visible' : 'hidden';
      el.style.transform = on ? 'none' : 'translateY(' + (dy || 0) + 'cqw)';
      el.style.transition = motionOn() ? (on ? 'opacity .3s var(--ease), transform .3s var(--ease), visibility 0s' : '') : 'none';
    };
    var fill = function (q) { // typing filters at once, as in the app
      var hit = q ? ALL.filter(function (a) { return a.toLowerCase().indexOf(q) === 0; }) : ALL;
      $('list').innerHTML = hit.map(function (a) {
        return '<li><span class="dot' + (DOTS[a] ? '' : ' fold') + '">' + (DOTS[a] || '') + '</span>' + a + '</li>';
      }).join('');
      return hit;
    };
    var caption = function (t) {
      var c = $('caption'); c.style.opacity = 0;
      setTimeout(function () { c.textContent = t || ' '; c.style.opacity = 1; }, motionOn() ? 200 : 0);
    };
    var visible = true, run = 0;
    new IntersectionObserver(function (es) { visible = es[0].isIntersecting; }).observe($('screen'));
    var reset = function () {
      show($('home'), true); show($('drawer'), false); show($('launched'), false);
      $('typed').textContent = ''; fill(''); caption('');
    };
    var demo = async function () {
      var id = ++run;
      reset();
      if (!motionOn()) return;
      var go = async function (ms) {
        await sleep(ms);
        while (run === id && (!visible || document.hidden)) await sleep(300);
        return run === id && motionOn();
      };
      if (!await go(2000)) return;
      for (;;) {
        caption('Swipe up for all apps');
        $('finger').animate([
          { opacity: 0, transform: 'translateY(0)' }, { opacity: 1, offset: .2 }, { opacity: 1, offset: .75 },
          { opacity: 0, transform: 'translateY(-48cqw)' }], { duration: 650, easing: 'cubic-bezier(.3,.6,.3,1)' });
        if (!await go(420)) return;
        show($('home'), false, -8); show($('drawer'), true);
        if (!await go(1000)) return;
        caption('Type a few letters');
        var word = 'cam';
        for (var i = 0; i < word.length; i++) {
          $('typed').textContent += word[i]; fill($('typed').textContent);
          if (!await go(i === word.length - 1 ? 520 : 380)) return;
        }
        caption('One match opens by itself');
        var row = $('list').firstElementChild; if (row) row.classList.add('hl');
        if (!await go(450)) return;
        $('launched').style.transform = 'scale(.92)'; show($('launched'), true);
        if (!await go(1300)) return;
        show($('launched'), false); show($('drawer'), false); $('typed').textContent = ''; fill('');
        show($('home'), true); caption('');
        if (!await go(3600)) return;
      }
    };
    demo();
    reduce.addEventListener('change', demo);
  }

  /* ---------- feature tour: each group plays through its pictures, pauses on hover or out of view,
     and stops for good once the visitor picks one ---------- */
  var load = function (slide) {
    if (slide) slide.querySelectorAll('img[data-src]').forEach(function (i) { i.src = i.dataset.src; i.removeAttribute('data-src'); });
  };
  var gals = Array.prototype.map.call(document.querySelectorAll('.gal'), function (gal) {
    var tabs = Array.prototype.slice.call(gal.querySelectorAll('[role=tab]'));
    var slides = Array.prototype.slice.call(gal.querySelectorAll('.slide'));
    var text = gal.querySelector('.active-text');
    var n = tabs.length, cur = 0, seen = false, hovering = false;
    var stop = function () { gal.classList.remove('auto'); };
    var select = function (k, focus) {
      load(slides[k]); load(slides[(k + 1) % n]);
      if (k === cur) return;
      var dir = ((k - cur + n) % n) <= n / 2 ? 1 : -1;
      slides[cur].style.setProperty('--x', (-dir * 26) + 'px');
      slides[k].style.setProperty('--x', (dir * 26) + 'px');
      void slides[k].offsetWidth; // start the new picture from its side
      tabs.forEach(function (t, i) {
        var on = i === k;
        t.setAttribute('aria-selected', on); t.tabIndex = on ? 0 : -1;
        slides[i].classList.toggle('on', on);
        if (on) slides[i].removeAttribute('aria-hidden'); else slides[i].setAttribute('aria-hidden', 'true');
      });
      if (text) text.textContent = tabs[k].querySelector('span').textContent;
      var strip = tabs[k].parentElement; // keep the chosen tab in view where the tabs scroll sideways (phones)
      if (strip.scrollWidth > strip.clientWidth) strip.scrollTo({ left: tabs[k].offsetLeft - 4, behavior: motionOn() ? 'smooth' : 'auto' });
      cur = k;
      if (focus) tabs[k].focus({ preventScroll: true });
    };
    var sync = function () {
      gal.classList.toggle('paused', hovering || !seen || document.hidden);
      if (!motionOn() || n < 2) stop();
    };
    gal.addEventListener('animationend', function (e) {
      if (e.animationName === 'fill' && gal.classList.contains('auto')) select((cur + 1) % n);
    });
    tabs.forEach(function (t, i) {
      t.addEventListener('click', function () { stop(); select(i); });
      t.addEventListener('keydown', function (e) {
        var k = { ArrowRight: 1, ArrowDown: 1, ArrowLeft: -1, ArrowUp: -1 }[e.key];
        if (k) { e.preventDefault(); stop(); select((cur + k + n) % n, true); }
      });
    });
    gal.addEventListener('pointerenter', function (e) { if (e.pointerType === 'mouse') { hovering = true; sync(); } });
    gal.addEventListener('pointerleave', function () { hovering = false; sync(); });
    gal.addEventListener('focusin', function () { hovering = true; sync(); });
    gal.addEventListener('focusout', function () { hovering = false; sync(); });
    var box = gal.querySelector('.slides'), sx = null;
    box.addEventListener('pointerdown', function (e) { sx = e.clientX; });
    box.addEventListener('pointerup', function (e) {
      if (sx === null) return;
      var dx = e.clientX - sx; sx = null;
      if (Math.abs(dx) > 40 && n > 1) { stop(); select((cur + (dx < 0 ? 1 : -1) + n) % n); }
    });
    new IntersectionObserver(function (es) {
      if (es[0].isIntersecting) { load(slides[cur]); load(slides[(cur + 1) % n]); }
    }, { rootMargin: '600px 0px' }).observe(gal);
    new IntersectionObserver(function (es) { seen = es[0].isIntersecting; sync(); }, { threshold: .35 }).observe(gal);
    sync();
    return sync;
  });
  document.addEventListener('visibilitychange', function () { gals.forEach(function (s) { s(); }); });

  /* ---------- pictures that cycle (the icon styles): while shown, step through every 1.5 s with the name in a chip,
     starting over each time the picture comes back. Tap steps by hand; with reduced motion only tapping does. ---------- */
  document.querySelectorAll('.frame.cycle').forEach(function (frame) {
    var steps = Array.prototype.slice.call(frame.querySelectorAll('.cyc'));
    var label = frame.querySelector('.cyc-label');
    var slide = frame.closest('.slide');
    var k = 0, timer = null, inView = false;
    var go = function (i) {
      k = (i + steps.length) % steps.length;
      steps.forEach(function (s, j) { s.classList.toggle('on', j === k); });
      if (!label) return;
      var text = steps[k].dataset.label;
      if (!motionOn()) { label.textContent = text; return; }
      label.style.opacity = 0;
      setTimeout(function () { label.textContent = text; label.style.opacity = 1; }, 200);
    };
    var sync = function () {
      var run = motionOn() && inView && !document.hidden && slide.classList.contains('on');
      if (run && !timer) timer = setInterval(function () { go(k + 1); }, 1500);
      if (!run && timer) { clearInterval(timer); timer = null; }
    };
    new MutationObserver(function () {
      if (!slide.classList.contains('on')) go(0); // back to the start, ready for next time
      sync();
    }).observe(slide, { attributes: true, attributeFilter: ['class'] });
    new IntersectionObserver(function (es) { inView = es[0].isIntersecting; sync(); }).observe(frame);
    document.addEventListener('visibilitychange', sync);
    reduce.addEventListener('change', sync);
    var sx = null; // a tap (not a swipe, which changes the feature) shows the next style
    frame.addEventListener('pointerdown', function (e) { sx = e.clientX; });
    frame.addEventListener('pointerup', function (e) {
      if (sx !== null && Math.abs(e.clientX - sx) < 10) {
        go(k + 1);
        if (timer) { clearInterval(timer); timer = null; sync(); }
      }
      sx = null;
    });
  });

  /* ---------- sections rise in as they scroll into view ---------- */
  var io = new IntersectionObserver(function (es) {
    es.forEach(function (e) { if (e.isIntersecting) { e.target.classList.remove('pre'); io.unobserve(e.target); } });
  }, { rootMargin: '0px 0px -8% 0px' });
  var reveals = function () {
    document.querySelectorAll('.reveal').forEach(function (el) {
      io.unobserve(el); el.classList.remove('pre');
      if (motionOn() && el.getBoundingClientRect().top > innerHeight * .92) { el.classList.add('pre'); io.observe(el); }
    });
  };
  reveals();

  reduce.addEventListener('change', function () {
    root.classList.toggle('anim', motionOn());
    gals.forEach(function (s) { s(); });
    reveals();
  });
})();
