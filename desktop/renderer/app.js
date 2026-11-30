'use strict';

// ---------------------------------------------------------------------------
// Storage
// ---------------------------------------------------------------------------

const store = {
  get(key, fallback) {
    try {
      const raw = localStorage.getItem(key);
      return raw === null ? fallback : JSON.parse(raw);
    } catch (e) {
      return fallback;
    }
  },
  set(key, value) {
    try {
      localStorage.setItem(key, JSON.stringify(value));
    } catch (e) {
      // storage unavailable: keep working in memory
    }
  },
};

const AI_TARGETS = [
  { id: 'claude', name: 'Claude', url: 'https://claude.ai/new' },
  { id: 'chatgpt', name: 'ChatGPT', url: 'https://chatgpt.com/' },
  { id: 'gemini', name: 'Gemini', url: 'https://gemini.google.com/app' },
  { id: 'perplexity', name: 'Perplexity', url: 'https://www.perplexity.ai/' },
];

const state = {
  prefixes: store.get('prefixes', []),
  defaultId: store.get('defaultId', null),
  selectedId: null,
  aiId: store.get('aiId', 'claude'),
  result: null,
  busy: false,
};
state.selectedId = state.defaultId;

// ---------------------------------------------------------------------------
// Helpers
// ---------------------------------------------------------------------------

const $ = (id) => document.getElementById(id);

function el(tag, props = {}, children = []) {
  const node = document.createElement(tag);
  for (const [k, v] of Object.entries(props)) {
    if (k === 'class') node.className = v;
    else if (k === 'text') node.textContent = v;
    else if (k.startsWith('on')) node.addEventListener(k.slice(2), v);
    else node.setAttribute(k, v);
  }
  for (const c of [].concat(children)) if (c) node.append(c);
  return node;
}

function uid() {
  return Date.now().toString(36) + Math.random().toString(36).slice(2, 8);
}

function selectedPrefix() {
  return state.prefixes.find((p) => p.id === state.selectedId) || null;
}

function aiTarget() {
  return AI_TARGETS.find((t) => t.id === state.aiId) || AI_TARGETS[0];
}

function textToCopy() {
  if (!state.result) return null;
  const prefix = selectedPrefix();
  const head = prefix ? prefix.text.trimEnd() : '';
  return head ? `${head}\n\n${state.result.text}` : state.result.text;
}

function savePrefixes() {
  store.set('prefixes', state.prefixes);
  store.set('defaultId', state.defaultId);
}

// ---------------------------------------------------------------------------
// Dialogs
// ---------------------------------------------------------------------------

let closeDialog = () => {};

function showDialog(content) {
  const overlay = $('overlay');
  const dialog = $('dialog');
  dialog.replaceChildren(...[].concat(content));
  overlay.hidden = false;
  closeDialog = () => {
    overlay.hidden = true;
    dialog.replaceChildren();
  };
}

$('overlay').addEventListener('mousedown', (e) => {
  if (e.target === $('overlay')) closeDialog();
});
document.addEventListener('keydown', (e) => {
  if (e.key === 'Escape') closeDialog();
});

function showPicker({ title, options, selectedId, onPick, footer }) {
  const rows = options.map((o) =>
    el(
      'button',
      {
        class: 'opt' + (o.id === selectedId ? ' selected' : ''),
        type: 'button',
        onclick: () => {
          closeDialog();
          onPick(o.id);
        },
      },
      [
        el('span', { class: 'opt-text' }, [
          el('span', { class: 'opt-title', text: o.title }),
          o.subtitle ? el('span', { class: 'opt-sub', text: o.subtitle }) : null,
        ]),
        o.tag ? el('span', { class: 'opt-tag', text: o.tag }) : null,
        o.id === selectedId ? el('span', { class: 'opt-check', text: '✓' }) : null,
      ]
    )
  );
  const parts = [el('h2', { text: title }), ...rows];
  if (footer) {
    parts.push(
      el('div', { class: 'dialog-buttons' }, [
        el('button', {
          class: 'text-btn',
          type: 'button',
          text: footer.label,
          onclick: () => {
            closeDialog();
            footer.onClick();
          },
        }),
      ])
    );
  }
  showDialog(parts);
}

// ---------------------------------------------------------------------------
// Home
// ---------------------------------------------------------------------------

function renderStage() {
  const stage = $('stage');
  stage.replaceChildren();
  const r = state.result;

  if (state.busy) {
    stage.append(el('div', { class: 'center' }, [el('div', { class: 'spinner' }), el('span', { text: 'Fetching transcript' })]));
  } else if (state.error) {
    stage.append(el('div', { class: 'center error', text: state.error }));
  } else if (r) {
    stage.append(
      el('div', { class: 'card' }, [
        el('div', { class: 'card-title', text: r.title || 'Untitled video' }),
        el('div', { class: 'card-meta', text: `${r.language}  ·  ${r.text.length.toLocaleString('en-US')} characters` }),
        el('hr'),
        el('div', { class: 'card-text', text: r.text }),
      ])
    );
  } else {
    stage.append(el('div', { class: 'center', text: 'Paste a link to get its transcript.' }));
  }

  $('actions').hidden = !r || state.busy || !!state.error;
  renderActions();
}

function renderActions() {
  const prefix = selectedPrefix();
  let label = 'None';
  if (prefix) label = prefix.id === state.defaultId ? `${prefix.name}  ·  default` : prefix.name;
  $('prefix-value').textContent = label;
  $('copy').textContent = prefix ? `Copy with “${prefix.name}”` : 'Copy';
  $('open').textContent = `Copy and open ${aiTarget().name}`;
}

function updateGo() {
  $('go').disabled = state.busy || !$('link').value.trim();
}

async function getTranscript() {
  const input = $('link').value.trim();
  if (!input || state.busy) return;
  state.busy = true;
  state.error = null;
  state.result = null;
  state.selectedId = state.defaultId;
  updateGo();
  renderStage();

  const res = await window.api.fetchTranscript(input);
  state.busy = false;
  if (res.ok) state.result = res.data;
  else state.error = res.error;
  updateGo();
  renderStage();
}

let copyTimer = null;
function flash(button, text, restore) {
  button.textContent = text;
  clearTimeout(copyTimer);
  copyTimer = setTimeout(restore, 1800);
}

async function copy() {
  const text = textToCopy();
  if (!text) return;
  await window.api.writeClipboard(text);
  flash($('copy'), 'Copied', renderActions);
}

async function copyAndOpen() {
  const text = textToCopy();
  if (!text) return;
  await window.api.writeClipboard(text);
  await window.api.openExternal(aiTarget().url);
  flash($('open'), 'Copied. Paste it in the chat.', renderActions);
}

$('link').addEventListener('input', updateGo);
$('link').addEventListener('keydown', (e) => {
  if (e.key === 'Enter') getTranscript();
});
$('paste').addEventListener('click', async () => {
  const text = (await window.api.readClipboard()).trim();
  if (text) {
    $('link').value = text;
    updateGo();
  }
});
$('go').addEventListener('click', getTranscript);
$('copy').addEventListener('click', copy);
$('open').addEventListener('click', copyAndOpen);

$('prefix-btn').addEventListener('click', () => {
  showPicker({
    title: 'Copy with prefix',
    selectedId: state.selectedId,
    options: [
      { id: '', title: 'None', subtitle: 'Copy the transcript only' },
      ...state.prefixes.map((p) => ({
        id: p.id,
        title: p.name,
        subtitle: p.text.split('\n')[0],
        tag: p.id === state.defaultId ? 'default' : '',
      })),
    ],
    onPick: (id) => {
      state.selectedId = id || null;
      renderActions();
    },
    footer: { label: 'Manage prefixes', onClick: () => showScreen('manage') },
  });
});

$('open-change').addEventListener('click', () => {
  showPicker({
    title: 'Copy and open',
    selectedId: state.aiId,
    options: AI_TARGETS.map((t) => ({ id: t.id, title: t.name, subtitle: 'Copies the text and opens the website' })),
    onPick: (id) => {
      state.aiId = id;
      store.set('aiId', id);
      renderActions();
    },
  });
});

// ---------------------------------------------------------------------------
// Prefix management
// ---------------------------------------------------------------------------

function showScreen(name) {
  $('home').hidden = name !== 'home';
  $('manage').hidden = name !== 'manage';
  if (name === 'manage') renderList();
  else renderActions();
}

function renderList() {
  const list = $('prefix-list');
  list.replaceChildren();
  if (!state.prefixes.length) {
    list.append(el('div', { class: 'empty', text: 'No prefixes yet.' }));
    return;
  }
  for (const p of state.prefixes) {
    const isDefault = p.id === state.defaultId;
    list.append(
      el('div', { class: 'pcard' + (isDefault ? ' is-default' : '') }, [
        el('div', { class: 'pcard-name', text: p.name }),
        el('div', { class: 'pcard-text', text: p.text }),
        el('div', { class: 'pcard-actions' }, [
          el('button', {
            class: 'text-btn' + (isDefault ? '' : ' quiet'),
            type: 'button',
            text: isDefault ? 'Default' : 'Set as default',
            onclick: () => {
              state.defaultId = isDefault ? null : p.id;
              savePrefixes();
              renderList();
            },
          }),
          el('span', { class: 'spacer' }),
          el('button', { class: 'text-btn', type: 'button', text: 'Edit', onclick: () => editPrefix(p) }),
          el('button', { class: 'text-btn danger', type: 'button', text: 'Delete', onclick: () => deletePrefix(p) }),
        ]),
      ])
    );
  }
}

function editPrefix(existing) {
  const name = el('input', { class: 'field', type: 'text', spellcheck: 'false' });
  const text = el('textarea', { class: 'field', rows: '6' });
  name.value = existing ? existing.name : '';
  text.value = existing ? existing.text : '';
  const save = el('button', { class: 'text-btn', type: 'button', text: 'Save' });

  const refresh = () => {
    save.disabled = !name.value.trim() || !text.value.trim();
    save.style.opacity = save.disabled ? '0.4' : '1';
  };
  name.addEventListener('input', refresh);
  text.addEventListener('input', refresh);
  save.addEventListener('click', () => {
    if (save.disabled) return;
    if (existing) {
      existing.name = name.value.trim();
      existing.text = text.value.trim();
    } else {
      state.prefixes.push({ id: uid(), name: name.value.trim(), text: text.value.trim() });
    }
    savePrefixes();
    closeDialog();
    renderList();
  });

  showDialog([
    el('h2', { text: existing ? 'Edit prefix' : 'New prefix' }),
    el('label', { text: 'Name' }),
    name,
    el('label', { text: 'Text before the transcript' }),
    text,
    el('div', { class: 'dialog-buttons' }, [
      el('button', { class: 'text-btn quiet', type: 'button', text: 'Cancel', onclick: () => closeDialog() }),
      save,
    ]),
  ]);
  refresh();
  name.focus();
}

function deletePrefix(p) {
  showDialog([
    el('h2', { text: 'Delete prefix?' }),
    el('p', { text: `“${p.name}” will be removed.` }),
    el('div', { class: 'dialog-buttons' }, [
      el('button', { class: 'text-btn quiet', type: 'button', text: 'Cancel', onclick: () => closeDialog() }),
      el('button', {
        class: 'text-btn danger',
        type: 'button',
        text: 'Delete',
        onclick: () => {
          state.prefixes = state.prefixes.filter((x) => x.id !== p.id);
          if (state.defaultId === p.id) state.defaultId = null;
          if (state.selectedId === p.id) state.selectedId = state.defaultId;
          savePrefixes();
          closeDialog();
          renderList();
        },
      }),
    ]),
  ]);
}

$('to-manage').addEventListener('click', () => showScreen('manage'));
$('back').addEventListener('click', () => showScreen('home'));
$('add').addEventListener('click', () => editPrefix(null));

// ---------------------------------------------------------------------------

renderStage();
updateGo();
