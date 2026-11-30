'use strict';

// Downloads the caption track of a YouTube video using the same internal
// player API the official mobile clients use. Runs in the main process, so
// there are no browser cross-origin limits.

class TranscriptError extends Error {}

const ID_RE = /^[A-Za-z0-9_-]{11}$/;
const URL_RE = /https?:\/\/\S+/;

function extractUrl(text) {
  const m = URL_RE.exec(String(text));
  return m ? m[0].replace(/[.,)\]]+$/, '') : null;
}

function extractVideoId(input) {
  const raw = String(input).trim();
  if (ID_RE.test(raw)) return raw;
  const link = extractUrl(raw);
  if (!link) return null;
  let url;
  try {
    url = new URL(link);
  } catch (e) {
    return null;
  }
  const host = url.hostname.toLowerCase();
  const segs = url.pathname.split('/').filter(Boolean);
  let candidate = null;
  if (host === 'youtu.be' || host.endsWith('.youtu.be')) {
    candidate = segs[0];
  } else if (host.includes('youtube.com') || host.includes('youtube-nocookie.com')) {
    if (segs[0] === 'watch') candidate = url.searchParams.get('v');
    else if (['shorts', 'embed', 'live', 'v', 'e'].includes(segs[0])) candidate = segs[1];
    else candidate = url.searchParams.get('v');
  }
  return candidate && ID_RE.test(candidate) ? candidate : null;
}

const CLIENTS = [
  {
    name: 'ANDROID',
    nameId: '3',
    version: '20.10.38',
    userAgent: 'com.google.android.youtube/20.10.38 (Linux; U; Android 11) gzip',
    extra: { androidSdkVersion: 30, osName: 'Android', osVersion: '11' },
  },
  {
    name: 'IOS',
    nameId: '5',
    version: '20.10.4',
    userAgent: 'com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)',
    extra: { deviceMake: 'Apple', deviceModel: 'iPhone16,2', osName: 'iPhone', osVersion: '18.3.2.22D82' },
  },
  {
    name: 'TVHTML5_SIMPLY_EMBEDDED_PLAYER',
    nameId: '85',
    version: '2.0',
    userAgent:
      'Mozilla/5.0 (PlayStation; PlayStation 4/12.00) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/15.4 Safari/605.1.15',
    extra: {},
    embed: true,
  },
];

async function requestPlayer(videoId, c) {
  const client = {
    clientName: c.name,
    clientVersion: c.version,
    hl: 'en',
    gl: 'US',
    utcOffsetMinutes: 0,
    ...c.extra,
  };
  const context = { client };
  if (c.embed) context.thirdParty = { embedUrl: `https://www.youtube.com/watch?v=${videoId}` };

  const response = await fetch('https://www.youtube.com/youtubei/v1/player?prettyPrint=false', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      'User-Agent': c.userAgent,
      'X-YouTube-Client-Name': c.nameId,
      'X-YouTube-Client-Version': c.version,
      Origin: 'https://www.youtube.com',
    },
    body: JSON.stringify({ context, videoId, contentCheckOk: true, racyCheckOk: true }),
    signal: AbortSignal.timeout(20000),
  });
  const raw = await response.text();
  if (!raw) return null;
  const root = JSON.parse(raw);

  const reason = (root.playabilityStatus && root.playabilityStatus.reason) || null;
  const title = (root.videoDetails && root.videoDetails.title) || '';
  const renderer = root.captions && root.captions.playerCaptionsTracklistRenderer;
  const tracks = ((renderer && renderer.captionTracks) || [])
    .filter((t) => t && t.baseUrl)
    .map((t) => ({
      url: t.baseUrl,
      languageCode: t.languageCode || '',
      label: (t.name && t.name.simpleText) || '',
      isAuto: t.kind === 'asr',
    }));
  const audio = renderer && renderer.audioTracks && renderer.audioTracks[0];
  const defaultIndex =
    audio && typeof audio.defaultCaptionTrackIndex === 'number' ? audio.defaultCaptionTrackIndex : -1;
  return { title, tracks, defaultIndex, reason };
}

function pickTrack(data) {
  if (data.defaultIndex >= 0 && data.tracks[data.defaultIndex]) return data.tracks[data.defaultIndex];
  return data.tracks.find((t) => !t.isAuto) || data.tracks[0];
}

async function download(baseUrl) {
  const url = baseUrl.includes('fmt=') ? baseUrl : `${baseUrl}&fmt=json3`;
  const response = await fetch(url, {
    headers: { 'User-Agent': CLIENTS[0].userAgent },
    signal: AbortSignal.timeout(30000),
  });
  if (!response.ok) {
    throw new TranscriptError(`YouTube refused the caption download (HTTP ${response.status}).`);
  }
  return response.text();
}

function decodeEntities(s) {
  const cp = (n) => {
    try {
      return String.fromCodePoint(n);
    } catch (e) {
      return '';
    }
  };
  return s
    .replace(/&#x([0-9a-f]+);/gi, (_, h) => cp(parseInt(h, 16)))
    .replace(/&#(\d+);/g, (_, d) => cp(parseInt(d, 10)))
    .replace(/&quot;/g, '"')
    .replace(/&apos;/g, "'")
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .replace(/&amp;/g, '&');
}

function parseJson3(body) {
  const events = JSON.parse(body).events || [];
  let out = '';
  let previousEnd = -1;
  for (const event of events) {
    if (!event || !Array.isArray(event.segs)) continue;
    const line = event.segs
      .map((s) => (s && s.utf8) || '')
      .join('')
      .replace(/\n/g, ' ')
      .trim();
    if (!line) continue;
    const start = event.tStartMs || 0;
    if (out) out += previousEnd >= 0 && start - previousEnd > 3000 ? '\n\n' : ' ';
    out += line;
    previousEnd = start + (event.dDurationMs || 0);
  }
  return out.replace(/[ \t]{2,}/g, ' ').trim();
}

function parseXml(body) {
  const lines = [];
  const block = /<(?:text|p)\b[^>]*>([\s\S]*?)<\/(?:text|p)>/g;
  let m;
  while ((m = block.exec(body)) !== null) {
    let s = m[1].replace(/<[^>]+>/g, '');
    s = decodeEntities(decodeEntities(s)).replace(/\n/g, ' ').trim();
    if (s) lines.push(s);
  }
  return lines.join(' ').replace(/\s{2,}/g, ' ').trim();
}

function parseCaptions(body) {
  const t = body.trimStart();
  if (t.startsWith('{')) return parseJson3(t);
  if (t.startsWith('<')) return parseXml(t);
  return '';
}

async function fetchTranscript(input) {
  const videoId = extractVideoId(input);
  if (!videoId) throw new TranscriptError('This does not look like a YouTube link.');

  let found = null;
  let lastReason = null;
  for (const c of CLIENTS) {
    let attempt = null;
    try {
      attempt = await requestPlayer(videoId, c);
    } catch (e) {
      if (e && (e.name === 'TimeoutError' || e.cause || e.name === 'TypeError')) {
        throw new TranscriptError('Network error. Check your connection and try again.');
      }
      attempt = null;
    }
    if (!attempt) continue;
    if (attempt.tracks.length) {
      found = attempt;
      break;
    }
    if (attempt.reason) lastReason = attempt.reason;
  }
  if (!found) throw new TranscriptError(lastReason || 'No captions are available for this video.');

  const track = pickTrack(found);
  const text = parseCaptions(await download(track.url));
  if (!text.trim()) throw new TranscriptError('The caption track came back empty.');

  let language = track.label || track.languageCode;
  if (track.isAuto && !/auto/i.test(language)) language += ' (auto-generated)';
  return { title: found.title, language, text };
}

module.exports = { fetchTranscript, extractUrl, extractVideoId, parseJson3, parseXml, TranscriptError };
