import { api } from './api.js';
import { clear, h } from './dom.js';

const ADVISORY = 'AI suggestion — check allergies and dietary needs.';

export function initMatch({ getAi }) {
  const ai = getAi() || { configured: false };
  const aiConfigured = Boolean(ai.configured);

  const form = document.getElementById('match-form');
  const input = document.getElementById('pantry-input');
  const submit = document.getElementById('match-submit');
  const aiNote = document.getElementById('match-ai-note');
  const messageEl = document.getElementById('match-message');
  const resultsEl = document.getElementById('match-results');

  let matchSeq = 0;
  let matching = false;

  if (!aiConfigured) {
    aiNote.hidden = false;
  }

  function setMessage(text, tone = 'info') {
    clear(messageEl);
    if (!text) {
      return;
    }
    messageEl.appendChild(h('p', {
      class: `message is-${tone}`,
      role: tone === 'error' ? 'alert' : null,
    }, text));
  }

  function setMatching(busy) {
    matching = busy;
    submit.disabled = busy;
    submit.textContent = busy ? 'Matching…' : 'Match';
    submit.setAttribute('aria-busy', busy ? 'true' : 'false');
    resultsEl.setAttribute('aria-busy', busy ? 'true' : 'false');
  }

  async function runMatch(rawPantry) {
    if (matching) {
      return;
    }
    const pantry = rawPantry.trim();
    if (!pantry) {
      setMessage('Enter at least one ingredient, separated by commas.', 'error');
      input.focus();
      return;
    }
    const seq = ++matchSeq;
    setMessage('');
    clear(resultsEl);
    setMatching(true);
    try {
      const data = await api.match(pantry);
      if (seq !== matchSeq) {
        return;
      }
      const results = data && Array.isArray(data.results) ? data.results : [];
      renderResults(results, pantry);
    } catch (error) {
      if (seq !== matchSeq) {
        return;
      }
      setMessage(error && error.message ? error.message : 'Could not match recipes. Try again.', 'error');
    } finally {
      if (seq === matchSeq) {
        setMatching(false);
      }
    }
  }

  function renderResults(results, pantry) {
    clear(resultsEl);
    if (results.length === 0) {
      setMessage(
        'No recipes match those ingredients yet. Add another ingredient you have, or save a recipe that uses what you entered.',
        'info',
      );
      return;
    }
    setMessage('');
    const fragment = document.createDocumentFragment();
    results.forEach((result, index) => {
      fragment.appendChild(buildResultCard(result, index, pantry));
    });
    resultsEl.appendChild(fragment);
  }

  function buildResultCard(result, index, pantry) {
    const recipe = result.recipe || {};
    const missing = Array.isArray(result.missing) ? result.missing : [];
    const complete = Boolean(result.complete);
    const coverage = Number.isFinite(result.coverage) ? Math.max(0, Math.min(100, result.coverage)) : 0;

    const fill = h('span', { class: 'coverage-fill' });
    fill.style.width = `${coverage}%`;

    const servingsLabel = recipe.servings === 1 ? '1 serving' : `${recipe.servings} servings`;
    const totalLabel = `${result.matchedCount} of ${result.totalCount} ingredient${result.totalCount === 1 ? '' : 's'} on hand`;

    const card = h('li', {
      class: 'result-card' + (complete ? ' is-complete' : ''),
      dataset: { recipeId: recipe.id || '' },
    },
      h('div', { class: 'result-head' },
        h('span', { class: 'rank', 'aria-label': `Rank ${index + 1}` }, `#${index + 1}`),
        h('h3', { class: 'result-title' }, recipe.title || 'Untitled recipe'),
        complete ? h('span', { class: 'badge badge-ready' }, 'Ready to cook') : null,
        h('div', { class: 'coverage' },
          h('strong', {}, `${coverage}%`),
          h('span', {}, 'match'),
        ),
      ),
      h('div', {
        class: 'coverage-track',
        role: 'img',
        'aria-label': `${coverage}% of ingredients on hand`,
      }, fill),
      h('div', { class: 'result-meta' },
        h('span', { class: 'meta-item' }, `${recipe.preparationTime} min prep`),
        h('span', { class: 'meta-item' }, servingsLabel),
        h('span', { class: 'meta-item' }, totalLabel),
      ),
    );

    if (complete) {
      card.appendChild(h('div', { class: 'result-actions' },
        h('p', { class: 'ready-note' }, 'You have everything this recipe needs.'),
      ));
      return card;
    }

    card.appendChild(h('div', { class: 'result-missing' },
      h('span', { class: 'missing-label' }, 'Missing'),
      missing.map((item) => h('span', { class: 'chip missing-chip' }, item)),
    ));

    const actions = h('div', { class: 'result-actions' });
    const slot = h('div', { class: 'swap-slot', 'aria-live': 'polite' });
    const button = h('button', { class: 'btn btn-ai btn-sm', type: 'button' }, 'Suggest swaps');
    actions.appendChild(button);
    card.appendChild(actions);
    card.appendChild(slot);

    if (!aiConfigured) {
      button.disabled = true;
      button.title = 'AI is off — set COOKWISE_AI_KEY in .env or the environment and restart the server to enable swap suggestions.';
      button.setAttribute('aria-describedby', 'match-ai-note');
      return card;
    }

    let state = { status: 'idle', data: null, error: null };

    function renderSwapState() {
      clear(slot);
      if (state.status === 'idle') {
        button.hidden = false;
        button.disabled = false;
        button.textContent = 'Suggest swaps';
        button.removeAttribute('aria-busy');
        return;
      }
      if (state.status === 'loading') {
        button.hidden = false;
        button.disabled = true;
        button.textContent = 'Thinking…';
        button.setAttribute('aria-busy', 'true');
        slot.appendChild(buildLoadingPanel(missing.length));
        return;
      }
      if (state.status === 'error') {
        button.hidden = false;
        button.disabled = false;
        button.textContent = 'Try again';
        button.removeAttribute('aria-busy');
        const message = state.error && state.error.message
          ? state.error.message
          : 'Could not get swap suggestions. Try again.';
        slot.appendChild(h('div', { class: 'ai-panel is-error', role: 'alert' },
          h('div', { class: 'ai-panel-head' },
            h('span', { class: 'ai-tag' }, 'AI'),
            h('h4', {}, 'Swap suggestions unavailable'),
          ),
          h('p', {}, message),
        ));
        return;
      }
      // Loaded: the panel replaces the button.
      button.hidden = true;
      button.disabled = true;
      button.removeAttribute('aria-busy');
      slot.appendChild(buildAiPanel(state.data));
    }

    async function requestSwaps() {
      if (state.status === 'loading') {
        return;
      }
      state = { status: 'loading', data: null, error: null };
      renderSwapState();
      try {
        // The pantry captured when the match ran is sent; the server still
        // recomputes the missing ingredients from the stored recipe.
        const data = await api.suggestSwaps(recipe.id, pantry);
        state = { status: 'loaded', data, error: null };
      } catch (error) {
        state = { status: 'error', data: null, error };
      }
      renderSwapState();
    }

    button.addEventListener('click', requestSwaps);
    renderSwapState();
    return card;
  }

  function buildLoadingPanel(missingCount) {
    return h('div', { class: 'ai-panel' },
      h('div', { class: 'ai-panel-head' },
        h('span', { class: 'ai-tag' }, 'AI'),
        h('h4', {}, 'Finding swaps'),
      ),
      h('div', { class: 'ai-panel-loading', role: 'status' },
        h('span', { class: 'spinner', 'aria-hidden': 'true' }),
        h('span', {}, `Asking AI for substitutes for ${missingCount} missing ingredient${missingCount === 1 ? '' : 's'}…`),
      ),
      h('p', { class: 'ai-advisory' }, ADVISORY),
    );
  }

  function buildAiPanel(data) {
    const safeData = data || {};
    const entries = Array.isArray(safeData.missing) ? safeData.missing : [];
    const panel = h('div', { class: 'ai-panel' });

    panel.appendChild(h('div', { class: 'ai-panel-head' },
      h('span', { class: 'ai-tag' }, 'AI'),
      h('h4', {}, 'Swap suggestions'),
      safeData.cached
        ? h('span', {
          class: 'cached-badge',
          title: 'Reused from this server session; no new AI request was made.',
        }, 'cached')
        : null,
    ));

    if (entries.length === 0) {
      panel.appendChild(h('p', { class: 'swap-none' }, 'No specific swaps were suggested for the missing items.'));
    }

    for (const entry of entries) {
      const substitutes = Array.isArray(entry.substitutes) ? entry.substitutes : [];
      const item = h('div', { class: 'swap-item' },
        h('h4', {}, 'Instead of ', h('span', {}, entry.ingredient || 'missing ingredient')),
      );
      if (substitutes.length === 0) {
        item.appendChild(h('p', { class: 'swap-none' }, 'No good substitute suggested — you may need to shop for this one.'));
      } else {
        item.appendChild(h('ul', { class: 'swap-list' }, substitutes.map((substitute) => h('li', {},
          h('div', { class: 'swap-line' },
            h('strong', {}, substitute.substitute || ''),
            substitute.amount ? h('span', { class: 'swap-amount' }, substitute.amount) : null,
          ),
          substitute.note ? h('p', { class: 'swap-note' }, substitute.note) : null,
        ))));
      }
      panel.appendChild(item);
    }

    if (safeData.tip) {
      panel.appendChild(h('p', { class: 'swap-tip' }, h('strong', {}, 'Tip: '), safeData.tip));
    }
    panel.appendChild(h('p', { class: 'ai-advisory' }, ADVISORY));
    return panel;
  }

  form.addEventListener('submit', (event) => {
    event.preventDefault();
    runMatch(input.value);
  });
}
