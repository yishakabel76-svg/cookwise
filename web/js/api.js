/** Thin fetch wrapper for the CookWise JSON API with a typed error class. */

export class ApiError extends Error {
  constructor(status, code, message, fields = {}) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
    this.code = code;
    this.fields = fields || {};
  }
}

async function request(path, { method = 'GET', body } = {}) {
  const options = { method, headers: { Accept: 'application/json' } };
  if (body !== undefined) {
    options.headers['Content-Type'] = 'application/json';
    options.body = JSON.stringify(body);
  }

  let response;
  try {
    response = await fetch(path, options);
  } catch (cause) {
    throw new ApiError(0, 'NETWORK_ERROR', 'Could not reach the CookWise server. Check that it is still running.');
  }

  if (response.status === 204) {
    return null;
  }

  const text = await response.text();
  let data = null;
  if (text) {
    try {
      data = JSON.parse(text);
    } catch (cause) {
      data = null;
    }
  }

  if (!response.ok) {
    const error = data && typeof data === 'object' && data.error ? data.error : {};
    throw new ApiError(
      response.status,
      error.code || 'HTTP_ERROR',
      error.message || `Request failed (HTTP ${response.status}).`,
      error.fields || {},
    );
  }
  return data;
}

export const api = {
  aiStatus: () => request('/api/ai/status'),
  listRecipes: (title) => {
    const trimmed = (title || '').trim();
    return request(trimmed ? `/api/recipes?title=${encodeURIComponent(trimmed)}` : '/api/recipes');
  },
  getRecipe: (id) => request(`/api/recipes/${encodeURIComponent(id)}`),
  createRecipe: (recipe) => request('/api/recipes', { method: 'POST', body: recipe }),
  updateRecipe: (id, recipe) => request(`/api/recipes/${encodeURIComponent(id)}`, { method: 'PUT', body: recipe }),
  deleteRecipe: (id) => request(`/api/recipes/${encodeURIComponent(id)}`, { method: 'DELETE' }),
  match: (ingredients) => request('/api/match', { method: 'POST', body: { ingredients } }),
  suggestSwaps: (recipeId, ingredients) =>
    request('/api/ai/swaps', { method: 'POST', body: { recipeId, ingredients } }),
  importRecipe: (text) => request('/api/ai/import', { method: 'POST', body: { text } }),
};
