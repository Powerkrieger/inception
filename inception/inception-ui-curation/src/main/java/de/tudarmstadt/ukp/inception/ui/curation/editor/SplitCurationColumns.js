/*
 * Licensed to the Technische Universität Darmstadt under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The Technische Universität Darmstadt
 * licenses this file to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

/*
 * Three-column curation layout: line the sentences up across the annotator columns and the
 * curator's editor, keep the three panes scrolled together, and let the annotators' brat views
 * follow the column width.
 *
 * Alignment: arcs and labels make the same sentence taller in one view than in another. Every brat
 * view publishes the natural height of each sentence on its SVG (data-sentence-heights); the
 * tallest rendering of each sentence becomes the minimum height for that sentence in all views
 * (brat's setSentenceMinHeights), so sentence N starts at the same height in all three panes.
 *
 * Scrolling: the panes are synced by sentence (the sentence numbers brat draws in its left
 * margin) rather than by pixel offset, so they stay together even while a view is being redrawn.
 */
var SplitCurationColumns = (function () {
  'use strict';

  var RERENDER_DELAY_MS = 250;

  function columns(splitter) {
    var left = splitter.querySelectorAll(':scope > .i7n-curation-column .i7n-curation-column-body');
    var middle = splitter.querySelector(':scope > .k-pane:not(.i7n-curation-column)');
    return { left: left[0], middle: middle, right: left[1] };
  }

  // The element that actually scrolls inside a pane - in the middle pane that may be the pane
  // itself or the editor's own scrolling container, depending on how the editor lays itself out.
  function scrollerIn(pane) {
    if (!pane) {
      return null;
    }
    var candidates = [pane].concat(Array.prototype.slice.call(pane.querySelectorAll('.scrolling')));
    for (var i = 0; i < candidates.length; i++) {
      if (candidates[i].scrollHeight > candidates[i].clientHeight + 1) {
        return candidates[i];
      }
    }
    return pane;
  }

  // Sentence number -> top of its marker, relative to the scroller's viewport, sorted by position
  function sentenceMarkers(scroller) {
    var top = scroller.getBoundingClientRect().top;
    var markers = [];
    scroller.querySelectorAll('g.sentnum text').forEach(function (t) {
      var n = parseInt(t.textContent, 10);
      if (!isNaN(n)) {
        markers.push({ n: n, y: t.getBoundingClientRect().top - top });
      }
    });
    markers.sort(function (a, b) { return a.y - b.y; });
    return markers;
  }

  // Where the scroller's top edge is, as sentence number + fraction of the way to the next one
  function anchorOf(scroller) {
    var m = sentenceMarkers(scroller);
    if (!m.length) {
      return null;
    }
    var i = 0;
    while (i + 1 < m.length && m[i + 1].y <= 0) {
      i++;
    }
    var next = i + 1 < m.length ? m[i + 1].y : scroller.scrollHeight - scroller.scrollTop;
    var span = next - m[i].y;
    return { n: m[i].n, f: span > 0 ? Math.max(0, Math.min(1, -m[i].y / span)) : 0 };
  }

  function scrollToAnchor(scroller, anchor) {
    var m = sentenceMarkers(scroller);
    for (var i = 0; i < m.length; i++) {
      if (m[i].n === anchor.n) {
        var next = i + 1 < m.length ? m[i + 1].y : scroller.scrollHeight - scroller.scrollTop;
        var offset = m[i].y + anchor.f * (next - m[i].y);
        return Math.round(scroller.scrollTop + offset);
      }
    }
    return null;
  }

  function rerenderBratViews(container) {
    container.querySelectorAll('*').forEach(function (el) {
      if (el.dispatcher && typeof el.dispatcher.post === 'function') {
        try {
          el.dispatcher.post('rerender');
        } catch (e) {
          // Nothing rendered yet - the next render uses the current width anyway
        }
      }
    });
  }

  // Where the view's SVG starts within the scroller's content, or null if there is none
  function viewOffset(scroller) {
    var svg = scroller.querySelector('svg[data-sentence-heights]');
    if (!svg) {
      return null;
    }
    return svg.getBoundingClientRect().top - scroller.getBoundingClientRect().top + scroller.scrollTop;
  }

  // Whether all views currently share the same sentence geometry
  function isAligned(splitter) {
    var views = bratViews(splitter);
    if (views.length < 2) {
      return false;
    }
    var height = views[0].svg.getAttribute('height');
    return views.every(function (v) {
      return v.svg.getAttribute('height') === height;
    });
  }

  // All brat views in the panes, with the element carrying their dispatcher and their SVG
  function bratViews(splitter) {
    var cols = columns(splitter);
    var views = [];
    [cols.left, cols.middle, cols.right].forEach(function (pane) {
      if (!pane) {
        return;
      }
      pane.querySelectorAll('*').forEach(function (el) {
        if (!el.dispatcher || typeof el.dispatcher.post !== 'function') {
          return;
        }
        var svg = el.querySelector('svg[data-sentence-heights]');
        if (svg) {
          views.push({ el: el, svg: svg });
        }
      });
    });
    return views;
  }

  // Give every sentence the height of its tallest rendering in every view. The natural heights
  // do not depend on the minimum heights, so after one round of re-rendering nothing changes
  // any more and no further requests are sent.
  function alignSentences(splitter) {
    var views = bratViews(splitter);
    if (views.length < 2) {
      return;
    }

    var heights = {};
    views.forEach(function (view) {
      var natural;
      try {
        natural = JSON.parse(view.svg.getAttribute('data-sentence-heights'));
      } catch (e) {
        return;
      }
      Object.keys(natural).forEach(function (sentence) {
        heights[sentence] = Math.max(heights[sentence] || 0, Math.ceil(natural[sentence]));
      });
    });

    equalizeViewTops(splitter, views);

    var key = JSON.stringify(heights);
    views.forEach(function (view) {
      if (view.el.i7nSentenceMinHeights !== key) {
        view.el.i7nSentenceMinHeights = key;
        try {
          view.el.dispatcher.post('setSentenceMinHeights', [heights]);
        } catch (e) {
          // View not ready - it reports its heights again once it has rendered
          view.el.i7nSentenceMinHeights = undefined;
        }
      }
    });
  }

  // The annotator columns have header bars above their views (annotator selector, name), the
  // curator's editor has none. Push the views that start higher down by the difference, so that
  // with all panes scrolled to the top the views - and thus their sentences - start level.
  function equalizeViewTops(splitter, views) {
    var cols = columns(splitter);
    var scrollers = [scrollerIn(cols.left), scrollerIn(cols.middle), scrollerIn(cols.right)]
      .filter(function (s) { return s; });

    // Position of each view's top within the page, independent of how far its pane is scrolled
    var tops = views.map(function (view) {
      var scroller = scrollers.filter(function (s) { return s.contains(view.el); })[0];
      var scrolled = scroller ? scroller.scrollTop : 0;
      var current = parseFloat(view.el.dataset.i7nTopOffset || '0');
      return { view: view, top: view.svg.getBoundingClientRect().top + scrolled - current };
    });

    var lowest = Math.max.apply(null, tops.map(function (t) { return t.top; }));
    tops.forEach(function (t) {
      var offset = Math.round(lowest - t.top);
      if (String(offset) !== t.view.el.dataset.i7nTopOffset) {
        t.view.el.dataset.i7nTopOffset = String(offset);
        t.view.el.style.marginTop = offset + 'px';
      }
    });
  }

  function init(splitterId) {
    var splitter = document.getElementById(splitterId);
    if (!splitter || splitter.dataset.i7nColumnsInit) {
      return;
    }
    splitter.dataset.i7nColumnsInit = 'true';

    // Scrolls we caused ourselves must not be propagated back
    var expected = new Map();

    splitter.addEventListener('scroll', function (evt) {
      var source = evt.target;
      if (!(source instanceof Element)) {
        return;
      }

      if (expected.has(source)) {
        var want = expected.get(source);
        expected.delete(source);
        if (Math.abs(source.scrollTop - want) <= 2) {
          return;
        }
      }

      var cols = columns(splitter);
      var scrollers = [scrollerIn(cols.left), scrollerIn(cols.middle), scrollerIn(cols.right)]
        .filter(function (s) { return s; });
      if (scrollers.indexOf(source) < 0) {
        return;
      }

      // Once the sentences are aligned, all views have the same geometry - keep the same position
      // in each view, corrected for what sits above the view in its pane (e.g. the annotator's
      // name). Until then (or if a view has no sentence heights), fall back to syncing by sentence.
      var aligned = isAligned(splitter);
      var sourceView = aligned ? viewOffset(source) : null;
      var anchor = sourceView === null ? anchorOf(source) : null;
      if (sourceView === null && !anchor) {
        return;
      }

      scrollers.forEach(function (target) {
        if (target === source) {
          return;
        }
        // Put the target's view at the same screen height as the source's view
        var top = sourceView !== null && viewOffset(target) !== null
          ? Math.round(target.scrollTop + target.querySelector('svg[data-sentence-heights]')
              .getBoundingClientRect().top - source.querySelector('svg[data-sentence-heights]')
              .getBoundingClientRect().top)
          : scrollToAnchor(target, anchor || anchorOf(source));
        if (top !== null && Math.abs(target.scrollTop - top) > 2) {
          expected.set(target, top);
          target.scrollTop = top;
        }
      });
    }, true);

    // Every render of a view (new document, page, merge, resize) republishes its sentence
    // heights - re-align then. Debounced, because the three views render one after the other.
    var alignTimer;
    new MutationObserver(function () {
      clearTimeout(alignTimer);
      alignTimer = setTimeout(function () {
        alignSentences(splitter);
      }, 50);
    }).observe(splitter, { subtree: true, attributes: true, attributeFilter: ['data-sentence-heights'] });

    // The annotators' views are laid out for the width they had when they were rendered - redraw
    // them when their column changes width (initial layout, dragging a splitter bar).
    if (window.ResizeObserver) {
      var widths = new Map();
      var timers = new Map();
      var observer = new ResizeObserver(function (entries) {
        entries.forEach(function (entry) {
          var w = Math.round(entry.contentRect.width);
          if (widths.get(entry.target) === w) {
            return;
          }
          widths.set(entry.target, w);
          clearTimeout(timers.get(entry.target));
          timers.set(entry.target, setTimeout(function () {
            rerenderBratViews(entry.target);
          }, RERENDER_DELAY_MS));
        });
      });
      var cols = columns(splitter);
      [cols.left, cols.right].forEach(function (c) {
        if (c) {
          observer.observe(c);
        }
      });
    }
  }

  return { init: init };
})();
