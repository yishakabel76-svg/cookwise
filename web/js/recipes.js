import { api, ApiError } from './api.js';
import { clear, h, showToast } from './dom.js';

const MAX_IMPORT_CHARS = 20000;
const FIELD_ORDER = ['title', 'ingredients', 'preparationTime', 'servings', 'steps'];

export function initRecipes({ getAi }) {
  const ai = getAi() || { configured: false };
  const aiConfigured = Boolean(ai.configured);

  const countEl = document.getElementById('recipes-count');
  const searchInput = document.getElementById('recipe-search');
  const btnImport = document.getElementById('btn-import');
  const btnAdd = document.getElementById('btn-add');
  const importOffHint = document.getElementById('import-off-hint');
  const table = document.getElementById('recipe-table');
  const tbody = document.getElementById('recipe-tbody');
  const emptyEl = document.getElementById('recipes-empty');
  const emptyTitle = document.getElementById('recipes-empty-title');
  const emptyText = document.getElementById('recipes-empty-text');
  const detailEl = document.getElementById('recipe-detail');

  const recipeDialog = document.getElementById('recipe-dialog');
  const recipeForm = document.getElementById('recipe-form');
  const recipeDialogTitle = document.getElementById('recipe-dialog-title');
  const recipeDialogSubtitle = document.getElementById('recipe-dialog-subtitle');
  const recipeNotice = document.getElementById('recipe-notice');
  const recipeFormError = document.getElementById('recipe-form-error');
  const recipeSave = document.getElementById('recipe-save');
  const recipeCancel = document.getElementById('recipe-cancel');
  const recipeClose = document.getElementById('recipe-close');

  const recipeInputs = {
    title: document.getElementById('recipe-title'),
    ingredients: document.getElementById('recipe-ingredients'),
    preparationTime: document.getElementById('recipe-prep'),
    servings: document.getElementById('recipe-servings'),
    steps: document.getElementById('recipe-steps'),
  };
  const errorEls = {
    title: document.getElementById('error-title'),
    ingredients: document.getElementById('error-ingredients'),
    preparationTime: document.getElementById('error-preparationTime'),
    servings: document.getElementById('error-servings'),
    steps: document.getElementById('error-steps'),
  };

  const importDialog = document.getElementById('import-dialog');
  const importForm = document.getElementById('import-form');
  const importText = document.getElementById('import-text');
  const importCounter = document.getElementById('import-counter');
  const importError = document.getElementById('import-error');
  const importAiOff = document.getElementById('import-ai-off');
  const importSubmit = document.getElementById('import-submit');
  const importCancel = document.getElementById('import-cancel');
  const importClose = document.getElementById('import-close');

  let recipes = [];
  let selectedId = null;
  let searchTerm = '';
  let loadSeq = 0;
  let searchTimer = null;
  let editingId = null;
  let saving = false;
  let importing = false;

  // ------------------------------------------------------------------
  // AI-dependent controls
  // ------------------------------------------------------------------

  if (aiConfigured) {
    btnImport.title = 'Paste recipe text and let AI fill the Add recipe form for review.';
  } else {
    btnImport.disabled = true;
    btnImport.title = 'AI is off — set COOKWISE_AI_KEY in .env or the environment and restart the server to enable import.';
    btnImport.setAttribute('aria-describedby', 'import-off-hint');
    importOffHint.hidden = false;
    importText.disabled = true;
    importSubmit.disabled = true;
    importAiOff.hidden = false;
  }

  // ------------------------------------------------------------------
  // Loading and rendering the list
  // ------------------------------------------------------------------

  function showEmpty(title, text) {
    emptyTitle.textContent = title;
    emptyText.textContent = text;
    emptyEl.hidden = false;
  }

  function countLabel(term, count) {
    if (term) {
      return count === 1 ? `1 recipe matches “${term}”` : `${count} recipes match “${term}”`;
    }
    if (count === 0) {
      return 'No recipes yet.';
    }
    return count === 1 ? '1 recipe in your collection.' : `${count} recipes in your collection.`;
  }

  function renderTable() {
    clear(tbody);
    const term = searchTerm.trim();
    countEl.textContent = countLabel(term, recipes.length);

    if (recipes.length === 0) {
      table.hidden = true;
      if (term) {
        showEmpty(`No recipes match “${term}”`, 'Try a different title or clear the search to see all recipes.');
      } else {
        showEmpty('No recipes yet', 'Add your first recipe with “+ Add recipe”, or import one from text when AI is on.');
      }
      return;
    }

    emptyEl.hidden = true;
    table.hidden = false;
    const fragment = document.createDocumentFragment();
    for (const recipe of recipes) {
      const selected = recipe.id === selectedId;
      const row = h('tr', {
        class: 'recipe-row' + (selected ? ' is-selected' : ''),
        dataset: { id: recipe.id },
        tabindex: '0',
        'aria-current': selected ? 'true' : null,
        'aria-label': `${recipe.title}, ${recipe.preparationTime} minutes, serves ${recipe.servings}`,
        on: {
          click: () => selectRecipe(recipe.id),
          keydown: (event) => {
            if (event.key === 'Enter' || event.key === ' ') {
              event.preventDefault();
              selectRecipe(recipe.id);
            }
          },
        },
      },
        h('td', {}, h('span', { class: 'id-chip' }, recipe.id)),
        h('td', {}, h('div', { class: 'title-cell' }, h('strong', {}, recipe.title))),
        h('td', { class: 'num' }, `${recipe.preparationTime} min`),
        h('td', { class: 'num' }, String(recipe.servings)),
        h('td', { class: 'num' }, String(recipe.ingredients.length)),
        h('td', { class: 'num' }, String(recipe.steps.length)),
      );
      fragment.appendChild(row);
    }
    tbody.appendChild(fragment);
  }

  function renderDetail() {
    clear(detailEl);
    const recipe = recipes.find((item) => item.id === selectedId);
    if (!recipe) {
      detailEl.appendChild(h('div', { class: 'detail-empty' },
        h('p', { class: 'empty-title' }, 'Select a recipe'),
        h('p', { class: 'empty-text' }, 'Choose a recipe from the list to see its ingredients and steps.'),
      ));
      return;
    }

    const ingredientCount = recipe.ingredients.length;
    const stepCount = recipe.steps.length;
    detailEl.appendChild(h('div', { class: 'detail-head' },
      h('span', { class: 'detail-id' }, recipe.id),
      h('h2', { class: 'detail-title' }, recipe.title),
      h('div', { class: 'meta-row' },
        h('span', { class: 'meta-pill' }, `${recipe.preparationTime} min prep`),
        h('span', { class: 'meta-pill' }, recipe.servings === 1 ? '1 serving' : `${recipe.servings} servings`),
        h('span', { class: 'meta-pill' }, `${ingredientCount} ingredient${ingredientCount === 1 ? '' : 's'}`),
        h('span', { class: 'meta-pill' }, `${stepCount} step${stepCount === 1 ? '' : 's'}`),
      ),
      h('div', { class: 'detail-actions' },
        h('button', {
          class: 'btn btn-secondary btn-sm',
          type: 'button',
          on: { click: () => openRecipeDialog({ mode: 'edit', recipe }) },
        }, 'Edit'),
        h('button', {
          class: 'btn btn-danger btn-sm',
          type: 'button',
          on: { click: () => deleteRecipe(recipe) },
        }, 'Delete'),
      ),
    ));
    detailEl.appendChild(h('section', { class: 'detail-section' },
      h('h3', {}, 'Ingredients'),
      h('ul', { class: 'ingredients-list' }, recipe.ingredients.map((item) => h('li', {}, item))),
    ));
    detailEl.appendChild(h('section', { class: 'detail-section' },
      h('h3', {}, 'Steps'),
      h('ol', { class: 'steps-list' }, recipe.steps.map((step) => h('li', {}, step))),
    ));
  }

  function selectRecipe(id) {
    selectedId = id;
    for (const row of tbody.querySelectorAll('.recipe-row')) {
      const selected = row.dataset.id === id;
      row.classList.toggle('is-selected', selected);
      if (selected) {
        row.setAttribute('aria-current', 'true');
      } else {
        row.removeAttribute('aria-current');
      }
    }
    renderDetail();
  }

  async function loadRecipes(term = searchTerm) {
    const seq = ++loadSeq;
    try {
      const data = await api.listRecipes(term);
      if (seq !== loadSeq) {
        return;
      }
      recipes = Array.isArray(data) ? data : [];
      if (selectedId && !recipes.some((recipe) => recipe.id === selectedId)) {
        selectedId = null;
      }
      renderTable();
      renderDetail();
    } catch (error) {
      if (seq !== loadSeq) {
        return;
      }
      recipes = [];
      selectedId = null;
      countEl.textContent = 'Recipes could not be loaded.';
      table.hidden = true;
      renderDetail();
      showEmpty('Could not load recipes', error.message || 'Make sure the CookWise server is still running, then refresh.');
      showToast(error.message || 'Could not load recipes.', 'error');
    }
  }

  // ------------------------------------------------------------------
  // Search
  // ------------------------------------------------------------------

  searchInput.addEventListener('input', () => {
    searchTerm = searchInput.value;
    window.clearTimeout(searchTimer);
    searchTimer = window.setTimeout(() => loadRecipes(searchTerm), 220);
  });
  searchInput.addEventListener('search', () => {
    searchTerm = searchInput.value;
    window.clearTimeout(searchTimer);
    loadRecipes(searchTerm);
  });
  searchInput.addEventListener('keydown', (event) => {
    if (event.key === 'Enter') {
      event.preventDefault();
      searchTerm = searchInput.value;
      window.clearTimeout(searchTimer);
      loadRecipes(searchTerm);
    }
  });

  // ------------------------------------------------------------------
  // Add / Edit dialog
  // ------------------------------------------------------------------

  function openDialog(dialog) {
    if (!dialog.open) {
      dialog.showModal();
    }
  }

  function setFieldError(field, message) {
    const errorEl = errorEls[field];
    const input = recipeInputs[field];
    if (!errorEl || !input) {
      return;
    }
    errorEl.textContent = message || '';
    const wrapper = input.closest('.field');
    if (wrapper) {
      wrapper.classList.toggle('has-error', Boolean(message));
    }
    if (message) {
      input.setAttribute('aria-invalid', 'true');
    } else {
      input.removeAttribute('aria-invalid');
    }
  }

  function clearRecipeErrors() {
    for (const field of FIELD_ORDER) {
      setFieldError(field, '');
    }
    showFormError('');
  }

  function showFormError(message) {
    recipeFormError.textContent = message || '';
    recipeFormError.hidden = !message;
  }

  for (const field of FIELD_ORDER) {
    recipeInputs[field].addEventListener('input', () => setFieldError(field, ''));
  }

  function setRecipeBusy(busy) {
    saving = busy;
    recipeSave.disabled = busy;
    recipeSave.textContent = busy ? 'Saving…' : 'Save recipe';
    recipeSave.setAttribute('aria-busy', busy ? 'true' : 'false');
    recipeCancel.disabled = busy;
    recipeClose.disabled = busy;
  }

  function openRecipeDialog({ mode, recipe = null, notice = '' }) {
    editingId = mode === 'edit' && recipe ? recipe.id : null;
    recipeDialogTitle.textContent = editingId ? 'Edit recipe' : 'Add recipe';
    recipeDialogSubtitle.textContent = editingId
      ? `Update ${editingId} in recipes.csv when you click Save.`
      : 'Saved to recipes.csv when you click Save.';
    recipeInputs.title.value = recipe && recipe.title != null ? recipe.title : '';
    recipeInputs.ingredients.value = recipe && Array.isArray(recipe.ingredients) ? recipe.ingredients.join('\n') : '';
    recipeInputs.preparationTime.value = recipe && recipe.preparationTime != null ? String(recipe.preparationTime) : '';
    recipeInputs.servings.value = recipe && recipe.servings != null ? String(recipe.servings) : '';
    recipeInputs.steps.value = recipe && Array.isArray(recipe.steps) ? recipe.steps.join('\n') : '';
    recipeNotice.textContent = notice || '';
    recipeNotice.hidden = !notice;
    clearRecipeErrors();
    setRecipeBusy(false);
    openDialog(recipeDialog);
    recipeInputs.title.focus();
  }

  function splitLines(value) {
    return value.split(/\r?\n/).map((line) => line.trim()).filter((line) => line.length > 0);
  }

  function parseWholeNumber(raw) {
    const value = raw.trim();
    if (!/^\d+$/.test(value)) {
      return null;
    }
    const number = Number(value);
    return Number.isSafeInteger(number) ? number : null;
  }

  function collectRecipeForm() {
    return {
      title: recipeInputs.title.value.trim(),
      ingredients: splitLines(recipeInputs.ingredients.value),
      preparationTime: parseWholeNumber(recipeInputs.preparationTime.value),
      servings: parseWholeNumber(recipeInputs.servings.value),
      steps: splitLines(recipeInputs.steps.value),
    };
  }

  function validateRecipePayload(payload) {
    const errors = {};
    if (!payload.title) {
      errors.title = 'Title is required.';
    }
    if (payload.ingredients.length === 0) {
      errors.ingredients = 'Add at least one ingredient.';
    }
    if (payload.preparationTime === null || payload.preparationTime < 1) {
      errors.preparationTime = 'Preparation time must be a whole number of at least 1 minute.';
    }
    if (payload.servings === null || payload.servings < 1) {
      errors.servings = 'Servings must be a whole number of at least 1.';
    }
    if (payload.steps.length === 0) {
      errors.steps = 'Add at least one step.';
    }
    return errors;
  }

  function handleRecipeSaveError(error) {
    if (error instanceof ApiError) {
      const fields = error.fields || {};
      const knownFields = FIELD_ORDER.filter((field) => fields[field]);
      if (knownFields.length > 0) {
        for (const field of knownFields) {
          setFieldError(field, fields[field]);
        }
        showFormError('Please fix the highlighted fields and try again.');
        recipeInputs[knownFields[0]].focus();
        return;
      }
      showFormError(error.message || 'Could not save the recipe.');
      return;
    }
    showFormError('Could not save the recipe. Check that the server is running.');
  }

  recipeForm.addEventListener('submit', async (event) => {
    event.preventDefault();
    if (saving) {
      return;
    }
    clearRecipeErrors();
    const payload = collectRecipeForm();
    const errors = validateRecipePayload(payload);
    const invalidFields = FIELD_ORDER.filter((field) => errors[field]);
    if (invalidFields.length > 0) {
      for (const field of invalidFields) {
        setFieldError(field, errors[field]);
      }
      recipeInputs[invalidFields[0]].focus();
      return;
    }

    setRecipeBusy(true);
    const wasEditing = Boolean(editingId);
    try {
      const saved = wasEditing ? await api.updateRecipe(editingId, payload) : await api.createRecipe(payload);
      recipeDialog.close();
      showToast(wasEditing ? `Updated “${saved.title}”` : `Saved “${saved.title}”`, 'ok');
      selectedId = saved.id;
      searchTerm = '';
      searchInput.value = '';
      await loadRecipes('');
      const row = Array.from(tbody.querySelectorAll('.recipe-row')).find((item) => item.dataset.id === saved.id);
      if (row) {
        row.focus({ preventScroll: true });
      }
    } catch (error) {
      handleRecipeSaveError(error);
    } finally {
      setRecipeBusy(false);
    }
  });

  recipeCancel.addEventListener('click', () => {
    if (!saving) {
      recipeDialog.close();
    }
  });
  recipeClose.addEventListener('click', () => {
    if (!saving) {
      recipeDialog.close();
    }
  });
  recipeDialog.addEventListener('cancel', (event) => {
    if (saving) {
      event.preventDefault();
    }
  });

  btnAdd.addEventListener('click', () => openRecipeDialog({ mode: 'add' }));

  async function deleteRecipe(recipe) {
    const confirmed = window.confirm(
      `Delete “${recipe.title}” (${recipe.id})?\n\nThis removes it from recipes.csv and cannot be undone.`,
    );
    if (!confirmed) {
      return;
    }
    try {
      await api.deleteRecipe(recipe.id);
      if (selectedId === recipe.id) {
        selectedId = null;
      }
      showToast(`Deleted “${recipe.title}”`, 'ok');
      await loadRecipes();
    } catch (error) {
      showToast(error.message || 'Could not delete the recipe.', 'error');
      if (error instanceof ApiError && error.status === 404) {
        selectedId = null;
        await loadRecipes();
      }
    }
  }

  // ------------------------------------------------------------------
  // Import from text dialog
  // ------------------------------------------------------------------

  function updateImportCounter() {
    const length = importText.value.length;
    importCounter.textContent = `${length.toLocaleString('en-US')} / ${MAX_IMPORT_CHARS.toLocaleString('en-US')} characters`;
    importCounter.classList.toggle('is-near', length > MAX_IMPORT_CHARS - 500);
  }

  function showImportError(message) {
    importError.textContent = message || '';
    importError.hidden = !message;
  }

  function setImportBusy(busy) {
    importing = busy;
    importSubmit.disabled = busy || !aiConfigured;
    importSubmit.textContent = busy ? 'Extracting…' : 'Extract recipe';
    importSubmit.setAttribute('aria-busy', busy ? 'true' : 'false');
    importText.readOnly = busy;
    importCancel.disabled = busy;
    importClose.disabled = busy;
  }

  importText.addEventListener('input', () => {
    updateImportCounter();
    showImportError('');
  });

  btnImport.addEventListener('click', () => {
    if (!aiConfigured) {
      return;
    }
    importText.value = '';
    importText.readOnly = false;
    updateImportCounter();
    showImportError('');
    importAiOff.hidden = true;
    importSubmit.disabled = false;
    importSubmit.textContent = 'Extract recipe';
    importSubmit.setAttribute('aria-busy', 'false');
    importCancel.disabled = false;
    importClose.disabled = false;
    openDialog(importDialog);
    importText.focus();
  });

  importForm.addEventListener('submit', async (event) => {
    event.preventDefault();
    if (importing) {
      return;
    }
    if (!aiConfigured) {
      showImportError('AI is not configured on the server.');
      return;
    }
    const text = importText.value.trim();
    if (!text) {
      showImportError('Paste some recipe text first.');
      importText.focus();
      return;
    }
    if (text.length > MAX_IMPORT_CHARS) {
      showImportError(`Recipe text must be ${MAX_IMPORT_CHARS.toLocaleString('en-US')} characters or fewer.`);
      return;
    }
    showImportError('');
    setImportBusy(true);
    try {
      const extracted = await api.importRecipe(text);
      importDialog.close();

      const missingNumbers = [];
      if (extracted.preparationTime == null) {
        missingNumbers.push('preparation time');
      }
      if (extracted.servings == null) {
        missingNumbers.push('servings');
      }
      let notice = 'AI extracted these fields from your text. Review and edit anything before saving — nothing has been saved yet.';
      if (missingNumbers.length > 0) {
        notice += ` The text did not state ${missingNumbers.join(' or ')} — fill ${missingNumbers.length === 1 ? 'it' : 'them'} in before saving.`;
      }

      openRecipeDialog({
        mode: 'add',
        notice,
        recipe: {
          title: extracted.title || '',
          ingredients: Array.isArray(extracted.ingredients) ? extracted.ingredients : [],
          preparationTime: extracted.preparationTime,
          servings: extracted.servings,
          steps: Array.isArray(extracted.steps) ? extracted.steps : [],
        },
      });
    } catch (error) {
      showImportError(error && error.message ? error.message : 'Could not extract a recipe from that text. Try again.');
    } finally {
      setImportBusy(false);
    }
  });

  importCancel.addEventListener('click', () => {
    if (!importing) {
      importDialog.close();
    }
  });
  importClose.addEventListener('click', () => {
    if (!importing) {
      importDialog.close();
    }
  });
  importDialog.addEventListener('cancel', (event) => {
    if (importing) {
      event.preventDefault();
    }
  });
  importDialog.addEventListener('close', () => {
    if (!importing) {
      showImportError('');
      setImportBusy(false);
    }
  });

  for (const dialog of [recipeDialog, importDialog]) {
    dialog.addEventListener('click', (event) => {
      if (event.target === dialog && !saving && !importing) {
        dialog.close();
      }
    });
  }

  // ------------------------------------------------------------------
  // Initial load
  // ------------------------------------------------------------------

  setImportBusy(false);
  updateImportCounter();
  loadRecipes('');
}
