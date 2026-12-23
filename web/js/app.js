import { api } from './api.js';
import { initMatch } from './match.js';
import { initRecipes } from './recipes.js';

const state = {
  ai: { configured: false, model: '', known: false },
};

const pill = document.getElementById('ai-pill');
const tabs = Array.from(document.querySelectorAll('.tab'));
const views = {
  recipes: document.getElementById('view-recipes'),
  match: document.getElementById('view-match'),
};

function updatePill() {
  const ai = state.ai;
  pill.classList.remove('is-ready', 'is-off', 'is-error');
  if (!ai.known) {
    pill.dataset.state = 'loading';
    pill.textContent = 'Checking AI…';
    pill.title = 'Checking whether AI features are configured on the server.';
  } else if (ai.configured) {
    pill.dataset.state = 'ready';
    pill.textContent = `AI ready · ${ai.model}`;
    pill.title = `AI features are on using ${ai.model}. Your API key stays on the server and is never sent to the browser.`;
  } else if (ai.error) {
    pill.dataset.state = 'error';
    pill.textContent = 'AI status unknown';
    pill.title = 'Could not check AI status. AI controls are disabled; make sure the CookWise server is running.';
  } else {
    pill.dataset.state = 'off';
    pill.textContent = 'AI off — no key';
    pill.title = 'AI features are off. Set COOKWISE_AI_KEY in .env or the environment and restart the server to enable swap suggestions and recipe import.';
  }
}

async function loadAiStatus() {
  try {
    const status = await api.aiStatus();
    state.ai = {
      configured: Boolean(status && status.configured),
      model: status && status.model ? String(status.model) : '',
      known: true,
      error: false,
    };
  } catch (error) {
    state.ai = { configured: false, model: '', known: true, error: true };
  }
  updatePill();
  return state.ai;
}

function activateTab(name, { focus = false, updateHash = true } = {}) {
  const target = Object.prototype.hasOwnProperty.call(views, name) ? name : 'recipes';
  for (const tab of tabs) {
    const selected = tab.dataset.view === target;
    tab.setAttribute('aria-selected', selected ? 'true' : 'false');
    tab.tabIndex = selected ? 0 : -1;
    if (selected && focus) {
      tab.focus();
    }
  }
  for (const [key, view] of Object.entries(views)) {
    view.hidden = key !== target;
  }
  if (updateHash) {
    const hash = target === 'match' ? '#match' : '#recipes';
    if (window.location.hash !== hash) {
      window.history.replaceState(null, '', hash);
    }
  }
}

function setupTabs() {
  tabs.forEach((tab, index) => {
    tab.addEventListener('click', () => activateTab(tab.dataset.view));
    tab.addEventListener('keydown', (event) => {
      let nextIndex = null;
      if (event.key === 'ArrowRight') {
        nextIndex = (index + 1) % tabs.length;
      } else if (event.key === 'ArrowLeft') {
        nextIndex = (index - 1 + tabs.length) % tabs.length;
      } else if (event.key === 'Home') {
        nextIndex = 0;
      } else if (event.key === 'End') {
        nextIndex = tabs.length - 1;
      }
      if (nextIndex !== null) {
        event.preventDefault();
        activateTab(tabs[nextIndex].dataset.view, { focus: true });
      }
    });
  });
  activateTab(window.location.hash === '#match' ? 'match' : 'recipes', { updateHash: false });
}

async function boot() {
  setupTabs();
  const ai = await loadAiStatus();
  const getAi = () => ai;
  initRecipes({ getAi });
  initMatch({ getAi });
}

boot();
