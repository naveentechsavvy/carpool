/* DriVIND website: scroll animations.
   Elements fade and rise into view as you scroll to them, with a short stagger between siblings.
   Elements with [data-play] get the class "in" when they come into view, which starts their own
   CSS animations (for example the car journey in "How it works").
   Nothing is hidden unless this script runs, and people who ask for reduced motion see everything at once. */
(function () {
  var reduce = window.matchMedia && window.matchMedia("(prefers-reduced-motion: reduce)").matches;
  var root = document.documentElement;

  var revealSelectors = [
    ".section-head", ".panel", ".bento .card", ".principle .badge", ".principle .wrap > div",
    ".safety .tile", ".sf-live", ".cm-card", ".safety .disclaimer", ".faq .side", ".qa details", ".final .box",
    ".glance", ".card.way", ".ways > *", ".data-head", ".cols > *", ".done", ".help", ".callout", "[data-rv]"
  ].join(",");

  if (reduce || !("IntersectionObserver" in window)) {
    document.querySelectorAll("[data-play]").forEach(function (el) { el.classList.add("in"); });
    if (reduce) document.querySelectorAll("svg").forEach(function (s) { if (s.pauseAnimations) s.pauseAnimations(); });
    return;
  }

  root.classList.add("js-motion");

  // inner-page titles rise in word by word
  document.querySelectorAll(".page-hero h1").forEach(function (h) {
    if (h.children.length) return;
    h.innerHTML = h.textContent.trim().split(/\s+/).map(function (w, i) {
      return '<span class="w" style="--i:' + i + '">' + w.replace(/&/g, "&amp;").replace(/</g, "&lt;") + "</span>";
    }).join(" ");
  });

  var items = Array.prototype.slice.call(document.querySelectorAll(revealSelectors));
  items.forEach(function (el) {
    if (el.closest(".journey, .site-footer")) return;   // the journey has its own choreography; the footer stays put
    var play = el.parentNode.closest("[data-play]");
    if (play) return;                                  // parts of a [data-play] block are animated by that block
    el.classList.add("rv");
    var sibs = Array.prototype.filter.call(el.parentNode.children, function (c) { return items.indexOf(c) !== -1; });
    var i = sibs.indexOf(el);
    el.style.setProperty("--rv-d", (Math.min(i, 6) * 90) + "ms");
  });

  var io = new IntersectionObserver(function (entries) {
    entries.forEach(function (e) {
      if (!e.isIntersecting) return;
      var el = e.target;
      el.classList.add("in");
      io.unobserve(el);
      if (el.classList.contains("rv")) {
        // once it has arrived, hand the element back to its own hover transitions
        setTimeout(function () {
          el.classList.remove("rv");
          if (!el.hasAttribute("data-play")) el.classList.remove("in");
          el.style.removeProperty("--rv-d");
        }, 1400);
      }
    });
  }, { threshold: 0.15, rootMargin: "0px 0px -8% 0px" });

  document.querySelectorAll(".rv, [data-play]").forEach(function (el) { io.observe(el); });
})();

/* Header menu: a marigold pill glides to the link under the mouse, and a little car drives along
   the header's road line to park under it (facing the way it is driving). */
(function () {
  var menu = document.querySelector(".site-header .menu");
  var header = document.querySelector(".site-header");
  if (!menu || !header) return;
  document.documentElement.classList.add("js-nav");

  var pill = document.createElement("span");
  pill.className = "nav-pill"; pill.setAttribute("aria-hidden", "true");
  menu.insertBefore(pill, menu.firstChild);

  var car = document.createElement("span");
  car.className = "nav-car"; car.setAttribute("aria-hidden", "true");
  car.innerHTML = '<svg viewBox="0 0 46 22"><path d="M6 15c0-1 .6-1.8 1.4-2.2L12 6.5C13 5 14.4 4 16.3 4h11.4c1.8 0 3.4.9 4.4 2.4l3.7 5.6h4.2c2.2 0 4 1.8 4 4v1H40a4 4 0 00-8 0H16a4 4 0 00-8 0H6v-2zm11-9l-3.4 6H23V6h-6zm8 0v6h9l-3.2-4.8c-.5-.8-1.3-1.2-2.2-1.2H25zM12 21a3 3 0 110-6 3 3 0 010 6zm24 0a3 3 0 110-6 3 3 0 010 6z"/></svg>';
  header.appendChild(car);

  var lastX = null, hideTimer, moveTimer;
  function go(a) {
    clearTimeout(hideTimer);
    var m = menu.getBoundingClientRect(), r = a.getBoundingClientRect(), h = header.getBoundingClientRect();
    pill.style.width = r.width + "px";
    pill.style.height = r.height + "px";
    pill.style.transform = "translate(" + (r.left - m.left) + "px," + (r.top - m.top) + "px)";
    pill.classList.add("on");

    var x = r.left + r.width / 2 - h.left;
    if (lastX === null) {                       // first link: the car drives in from the left
      car.classList.remove("back");
      car.style.transition = "none"; car.style.left = (x - 70) + "px";
      void car.offsetWidth; car.style.transition = "";
    } else if (Math.abs(x - lastX) > 1) {
      car.classList.toggle("back", x < lastX);
    }
    car.classList.add("on", "moving");
    clearTimeout(moveTimer); moveTimer = setTimeout(function () { car.classList.remove("moving"); }, 650);
    car.style.left = x + "px";
    lastX = x;
  }
  function leave() {
    hideTimer = setTimeout(function () { pill.classList.remove("on"); car.classList.remove("on", "moving"); lastX = null; }, 400);
  }
  Array.prototype.forEach.call(menu.querySelectorAll("a"), function (a) {
    a.addEventListener("mouseenter", function () { go(a); });
    a.addEventListener("focus", function () { go(a); });
    a.addEventListener("blur", leave);
  });
  menu.addEventListener("mouseleave", leave);
})();

/* Download links. When the app is live on Google Play, paste its address here, for example
   "https://play.google.com/store/apps/details?id=com.drivind.app". Every Download button and
   the Google Play badge will then open the store, and "Coming soon on" becomes "Get it on". */
var PLAY_STORE_URL = "";

(function () {
  var live = /^https:\/\//.test(PLAY_STORE_URL);
  Array.prototype.forEach.call(document.querySelectorAll("[data-play-link]"), function (a) {
    if (live) {
      a.href = PLAY_STORE_URL; a.target = "_blank"; a.rel = "noopener";
      if (a.classList.contains("store-badge")) a.setAttribute("aria-label", "Get it on Google Play");
    } else if (a.classList.contains("store-badge")) {
      a.setAttribute("aria-disabled", "true");        // nothing to open yet
      a.addEventListener("click", function (e) { e.preventDefault(); });
    }
  });
  if (live) {
    Array.prototype.forEach.call(document.querySelectorAll("[data-play-label]"), function (el) { el.textContent = "GET IT ON"; });
    Array.prototype.forEach.call(document.querySelectorAll(".soon"), function (el) { el.lastChild.textContent = "Now on Google Play"; });
  }
})();

/* FAQ: topic chips + search filter the questions, answers slide open and closed (one at a time),
   and each question has its own link (#faq-refund-time etc.) that opens it. Without this script
   the questions still work as plain <details>. */
(function () {
  var box = document.querySelector("#faq .qa");
  if (!box) return;
  document.documentElement.classList.add("js-faq");
  var items = Array.prototype.slice.call(box.querySelectorAll("details"));
  var chips = Array.prototype.slice.call(document.querySelectorAll("#faq .fq-chip"));
  var input = document.querySelector("#faq .fq-search input");
  var empty = document.querySelector("#faq .fq-empty");
  var more = document.querySelector("#faq .fq-more");
  var FOLD = 6, expanded = false;
  var cat = "all";

  chips.forEach(function (c) {             // keep the counts on the topic chips right
    var n = c.dataset.cat === "all" ? items.length : items.filter(function (d) { return d.dataset.cat === c.dataset.cat; }).length;
    var sp = c.querySelector("span"); if (sp) sp.textContent = n;
  });
  items.forEach(function (d) {
    var qt = d.querySelector(".qt");
    d._q = qt.textContent;
    d._text = (d._q + " " + d.querySelector(".ans").textContent).toLowerCase();
  });

  function setOpen(d, open) {
    if (open === d.open && !d.classList.contains("closing")) return;
    clearTimeout(d._t);
    if (open) {
      d.classList.remove("closing");
      d.open = true; d.classList.add("opening");
      void d.offsetHeight;
      d.classList.remove("opening");
    } else {
      d.classList.add("closing");
      d._t = setTimeout(function () { d.open = false; d.classList.remove("closing"); }, 340);
    }
  }

  items.forEach(function (d) {
    d.querySelector("summary").addEventListener("click", function (e) {
      e.preventDefault();
      var opening = !d.open || d.classList.contains("closing");
      if (opening) items.forEach(function (o) { if (o !== d && o.open) setOpen(o, false); });
      setOpen(d, opening);
      if (opening && history.replaceState) history.replaceState(null, "", "#" + d.id);
    });
  });

  function esc(s) { return s.replace(/&/g, "&amp;").replace(/</g, "&lt;"); }
  function apply() {
    var q = (input && input.value || "").trim().toLowerCase();
    var shown = 0;
    items.forEach(function (d) {
      var ok = (cat === "all" || d.dataset.cat === cat) && (!q || d._text.indexOf(q) > -1);
      d.classList.toggle("fq-hide", !ok);
      if (ok) shown++;
      var qt = d.querySelector(".qt");
      var i = q ? d._q.toLowerCase().indexOf(q) : -1;
      qt.innerHTML = i < 0 ? esc(d._q)
        : esc(d._q.slice(0, i)) + '<mark class="fq-hit">' + esc(d._q.slice(i, i + q.length)) + "</mark>" + esc(d._q.slice(i + q.length));
    });
    if (empty) empty.hidden = shown > 0;
    // "All" with no search shows the first few, with a button for the rest
    var fold = cat === "all" && !q && !expanded;
    items.forEach(function (d, i) { d.classList.toggle("fq-fold", fold && i >= FOLD && !d.open); });
    if (more) { more.hidden = !fold; more.querySelector("span").textContent = "+" + (items.length - FOLD); }
    // while searching, open the first match so the answer is right there
    if (q) {
      var first = items.filter(function (d) { return !d.classList.contains("fq-hide"); })[0];
      items.forEach(function (d) { if (d !== first && d.open) setOpen(d, false); });
      if (first) setOpen(first, true);
    }
  }

  chips.forEach(function (c) {
    c.addEventListener("click", function () {
      cat = c.dataset.cat;
      chips.forEach(function (o) { o.setAttribute("aria-pressed", String(o === c)); });
      apply();
    });
  });
  if (input) input.addEventListener("input", apply);
  if (more) more.addEventListener("click", function () { expanded = true; apply(); });

  function openFromHash() {
    var d = location.hash && document.getElementById(location.hash.slice(1));
    if (!d || items.indexOf(d) < 0) return;
    if (d.classList.contains("fq-fold") || d.classList.contains("fq-hide")) { expanded = true; cat = "all"; if (input) input.value = ""; chips.forEach(function (o) { o.setAttribute("aria-pressed", String(o.dataset.cat === "all")); }); apply(); }
    items.forEach(function (o) { if (o !== d && o.open) setOpen(o, false); });
    setOpen(d, true);
    setTimeout(function () { d.scrollIntoView({ behavior: "smooth", block: "start" }); }, 60);
  }
  apply();
  window.addEventListener("hashchange", openFromHash);
  openFromHash();
})();

/* "Get ready" scene: plays once when it scrolls into view. The car comes along a winding road, stops for
   the waiting person, drives a road shaped like a D (drawn behind it), and the app logo appears; then the
   real logo.svg takes over so the end result is exactly the logo. Replay button afterwards. */
(function () {
  var scene = document.querySelector("[data-scene]");
  if (!scene) return;
  var move = scene.querySelector("#scMove");
  var A = scene.querySelector("#scA");
  var replay = scene.querySelector(".sc-replay");
  var reduce = window.matchMedia && window.matchMedia("(prefers-reduced-motion: reduce)").matches;
  if (reduce || !move || !move.beginElement || !A.getTotalLength || !("IntersectionObserver" in window)) { scene.classList.add("done"); return; }

  // stop exactly where the person waits (x = -80 on the winding road)
  var len = A.getTotalLength(), lo = 0, hi = len;
  for (var i = 0; i < 30; i++) { var mid = (lo + hi) / 2; if (A.getPointAtLength(mid).x < -80) lo = mid; else hi = mid; }
  // key points along the whole drive: pickup stop, start of the D, end of the D loop, parked
  function L(d) { var p = document.createElementNS("http://www.w3.org/2000/svg", "path"); p.setAttribute("d", d); A.parentNode.appendChild(p); var n = p.getTotalLength(); p.remove(); return n; }
  var loop = L("M300 836 V188 H462 C664 188 776 330 776 512 C776 694 664 836 462 836 H350");
  var tail = L("M350 836 Q300 836 300 786 V600");
  var total = len + loop + tail;
  move.setAttribute("keyPoints", [0, lo / total, lo / total, len / total, (len + loop) / total, 1].map(function (n) { return n.toFixed(4); }).join(";"));

  var timers = [];
  function play() {
    timers.forEach(clearTimeout); timers = [];
    scene.classList.remove("play", "ended", "done");
    void scene.offsetWidth;
    scene.classList.add("play");
    move.beginElement();
    timers.push(setTimeout(function () { scene.classList.add("ended"); }, 10400));
  }
  var io = new IntersectionObserver(function (es) {
    if (es[0].isIntersecting) { io.disconnect(); setTimeout(play, 300); }
  }, { threshold: 0.45 });
  io.observe(scene);
  replay.addEventListener("click", play);
})();
