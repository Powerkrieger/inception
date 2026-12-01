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
 * Three-column curation layout: keep the annotator columns and the curator's editor scrolled to
 * the same sentence, and let the annotators' brat views follow the column width.
 *
 * All three panes show the same window of sentences, but at different heights - arcs and labels
 * make an annotator's rendering of a sentence much taller or shorter than the curator's. So the
 * panes are aligned by sentence (the sentence numbers brat draws in its left margin), not by
 * pixel offset: the sentence at the top of the scrolled pane, and how far into it the pane is
 * scrolled, is carried over to the other panes.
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

      var anchor = anchorOf(source);
      if (!anchor) {
        return;
      }

      scrollers.forEach(function (target) {
        if (target === source) {
          return;
        }
        var top = scrollToAnchor(target, anchor);
        if (top !== null && Math.abs(target.scrollTop - top) > 2) {
          expected.set(target, top);
          target.scrollTop = top;
        }
      });
    }, true);

    // The curator's editor shows the whole page of sentences in far less height than the
    // annotators' views, so it can hardly scroll and rarely drives the sync. Clicking into it
    // brings the clicked sentence to the top of both annotator columns instead.
    splitter.addEventListener('click', function (evt) {
      var cols = columns(splitter);
      if (!cols.middle || !cols.middle.contains(evt.target)) {
        return;
      }

      var scroller = scrollerIn(cols.middle);
      var clickY = evt.clientY - scroller.getBoundingClientRect().top;
      var m = sentenceMarkers(scroller);
      var hit = null;
      for (var i = 0; i < m.length; i++) {
        // A sentence's marker sits on its first line - the click belongs to the last marker
        // above it (with a little slack for clicks on the first line itself).
        if (m[i].y <= clickY + 4) {
          hit = m[i];
        }
      }
      if (!hit) {
        return;
      }

      [cols.left, cols.right].forEach(function (pane) {
        var target = scrollerIn(pane);
        var top = target ? scrollToAnchor(target, { n: hit.n, f: 0 }) : null;
        if (top !== null) {
          // Leave the line above the marker visible - arcs start above the text
          top = Math.max(0, top - 24);
          expected.set(target, top);
          target.scrollTop = top;
        }
      });
    }, true);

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
