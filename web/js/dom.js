/**
 * Small DOM helpers. Every piece of dynamic text goes in as a text node via
 * textContent / createTextNode; this module never uses innerHTML.
 */

export function h(tag, props, ...children) {
  const element = document.createElement(tag);
  if (props) {
    for (const [key, value] of Object.entries(props)) {
      if (value === null || value === undefined || value === false) {
        continue;
      }
      if (key === 'class') {
        element.className = value;
      } else if (key === 'text') {
        element.textContent = value;
      } else if (key === 'dataset') {
        Object.assign(element.dataset, value);
      } else if (key === 'on') {
        for (const [eventName, handler] of Object.entries(value)) {
          element.addEventListener(eventName, handler);
        }
      } else if (key === 'styleWidth') {
        // Only used for app-computed percentages such as coverage bars.
        element.style.width = value;
      } else if (value === true) {
        element.setAttribute(key, '');
      } else {
        element.setAttribute(key, String(value));
      }
    }
  }
  append(element, children);
  return element;
}

function append(element, children) {
  for (const child of children) {
    if (child === null || child === undefined || child === false) {
      continue;
    }
    if (Array.isArray(child)) {
      append(element, child);
    } else if (child instanceof Node) {
      element.appendChild(child);
    } else {
      element.appendChild(document.createTextNode(String(child)));
    }
  }
}

export function clear(element) {
  while (element.firstChild) {
    element.removeChild(element.firstChild);
  }
}

let toastTimer = null;

export function showToast(message, tone = 'ok') {
  const toast = document.getElementById('toast');
  if (!toast) {
    return;
  }
  toast.textContent = message;
  toast.dataset.tone = tone;
  toast.classList.add('is-visible');
  if (toastTimer) {
    window.clearTimeout(toastTimer);
  }
  toastTimer = window.setTimeout(() => {
    toast.classList.remove('is-visible');
  }, 3200);
}
