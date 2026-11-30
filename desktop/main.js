'use strict';

const { app, BrowserWindow, ipcMain, clipboard, shell, Menu } = require('electron');
const path = require('path');
const { fetchTranscript } = require('./transcript');

// The app only ever loads its own local page, and some Linux setups refuse to
// start Electron's sandbox helper from an AppImage.
if (process.platform === 'linux') app.commandLine.appendSwitch('no-sandbox');

const ALLOWED_HOSTS = new Set([
  'claude.ai',
  'chatgpt.com',
  'gemini.google.com',
  'www.perplexity.ai',
]);

function createWindow() {
  const win = new BrowserWindow({
    width: 920,
    height: 780,
    minWidth: 420,
    minHeight: 560,
    backgroundColor: '#0B0B0D',
    autoHideMenuBar: true,
    title: 'Video Transcript',
    webPreferences: {
      preload: path.join(__dirname, 'preload.js'),
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: true,
    },
  });
  win.loadFile(path.join(__dirname, 'renderer', 'index.html'));
  win.webContents.setWindowOpenHandler(() => ({ action: 'deny' }));
  win.webContents.on('will-navigate', (event) => event.preventDefault());
}

app.whenReady().then(() => {
  if (process.platform === 'darwin') {
    Menu.setApplicationMenu(
      Menu.buildFromTemplate([{ role: 'appMenu' }, { role: 'editMenu' }, { role: 'windowMenu' }])
    );
  } else {
    Menu.setApplicationMenu(null);
  }
  createWindow();
  app.on('activate', () => {
    if (BrowserWindow.getAllWindows().length === 0) createWindow();
  });
});

app.on('window-all-closed', () => {
  if (process.platform !== 'darwin') app.quit();
});

ipcMain.handle('transcript:fetch', async (_event, input) => {
  try {
    return { ok: true, data: await fetchTranscript(String(input)) };
  } catch (err) {
    const known = err && err.constructor && err.constructor.name === 'TranscriptError';
    return { ok: false, error: known ? err.message : `Unexpected error: ${err && err.message}` };
  }
});

ipcMain.handle('clipboard:read', () => clipboard.readText());

ipcMain.handle('clipboard:write', (_event, text) => {
  clipboard.writeText(String(text));
  return true;
});

ipcMain.handle('open:external', async (_event, url) => {
  try {
    const parsed = new URL(String(url));
    if (parsed.protocol === 'https:' && ALLOWED_HOSTS.has(parsed.hostname)) {
      await shell.openExternal(parsed.toString());
      return true;
    }
  } catch (e) {
    // fall through
  }
  return false;
});
