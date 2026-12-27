// Shows how many clean events of a dataset arrived in the last hour, and how old the newest is (PRD-026
// FR-003). People sign in at Keycloak with the authorization code flow and PKCE; the token stays in memory.
const REFRESH_MILLISECONDS = 2000;
const SVG = 'http://www.w3.org/2000/svg';
const [WIDTH, HEIGHT, LEFT, BOTTOM, TOP] = [900, 220, 44, 24, 12];
const page = `${location.origin}${location.pathname}`;
const element = (id) => document.getElementById(id);
const clock = new Intl.DateTimeFormat(undefined, { hour: '2-digit', minute: '2-digit' });

let settings;
let session;

function encoded(bytes) {
  return btoa(String.fromCharCode(...new Uint8Array(bytes)))
    .replaceAll('+', '-').replaceAll('/', '_').replaceAll('=', '');
}

function endpoint(name) {
  return `${settings.issuer}/protocol/openid-connect/${name}`;
}

async function signIn() {
  const verifier = encoded(crypto.getRandomValues(new Uint8Array(32)));
  const state = encoded(crypto.getRandomValues(new Uint8Array(16)));
  sessionStorage.setItem('sign-in', JSON.stringify({ verifier, state }));
  const challenge = encoded(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(verifier)));
  location.assign(`${endpoint('auth')}?${new URLSearchParams({
    client_id: settings.clientId, response_type: 'code', scope: 'openid', redirect_uri: page, state,
    code_challenge: challenge, code_challenge_method: 'S256',
  })}`);
  return new Promise(() => {}); // The browser leaves the page.
}

async function takeToken(grant) {
  const answer = await fetch(endpoint('token'), {
    method: 'POST', body: new URLSearchParams({ client_id: settings.clientId, ...grant }),
  });
  if (!answer.ok) {
    return false;
  }
  const token = await answer.json();
  session = {
    access: token.access_token, refresh: token.refresh_token,
    until: performance.now() + (token.expires_in - 30) * 1000,
  };
  return true;
}

async function start() {
  const answer = new URLSearchParams(location.search);
  const asked = JSON.parse(sessionStorage.getItem('sign-in') ?? '{}');
  sessionStorage.removeItem('sign-in');
  history.replaceState(null, '', page);
  if (answer.has('error')) {
    throw new Error('Keycloak did not sign you in. Load the page again to try once more.');
  }
  const isAnswer = answer.has('code') && asked.state !== undefined && answer.get('state') === asked.state;
  if (!isAnswer || !(await takeToken({
    grant_type: 'authorization_code', code: answer.get('code'), redirect_uri: page, code_verifier: asked.verifier,
  }))) {
    await signIn();
  }
}

async function read(dataset) {
  if (performance.now() > session.until
      && !(await takeToken({ grant_type: 'refresh_token', refresh_token: session.refresh }))) {
    await signIn();
  }
  const answer = await fetch(`/v1/live-boards/${dataset}`, { headers: { Authorization: `Bearer ${session.access}` } });
  if (answer.status === 401) {
    await signIn();
  }
  if (answer.status === 403) {
    throw new Error('You need the role "reader" of the client "etl-api" to see this board.');
  }
  if (!answer.ok) {
    throw new Error(`The board cannot be read at the moment (HTTP ${answer.status}).`);
  }
  return answer.json();
}

function age(seconds) {
  if (seconds < 60) {
    return `${seconds} s`;
  }
  return seconds < 3600 ? `${Math.floor(seconds / 60)} min` : `${Math.floor(seconds / 3600)} h`;
}

function drawn(name, attributes, parent) {
  const node = document.createElementNS(SVG, name);
  Object.entries(attributes).forEach(([key, value]) => node.setAttribute(key, value));
  parent.append(node);
  return node;
}

/** A round number that is not below the largest value. */
function ceiling(value) {
  const power = 10 ** Math.floor(Math.log10(Math.max(value, 1)));
  return Math.max([1, 2, 5, 10].map((step) => step * power).find((step) => step >= value), 2);
}

function chart(minutes) {
  const svg = document.createElementNS(SVG, 'svg');
  svg.setAttribute('viewBox', `0 0 ${WIDTH} ${HEIGHT}`);
  svg.setAttribute('role', 'group');
  svg.setAttribute('aria-label', 'Events per minute in the last hour');
  const top = ceiling(Math.max(...minutes.map((minute) => minute.events)));
  const height = HEIGHT - BOTTOM - TOP;
  [0, top / 2, top].forEach((value) => {
    const y = TOP + height * (1 - value / top);
    drawn('line', { class: 'grid', x1: LEFT, x2: WIDTH, y1: y, y2: y }, svg);
    drawn('text', { x: LEFT - 8, y: y + 4, 'text-anchor': 'end' }, svg).textContent = value.toLocaleString();
  });
  const band = (WIDTH - LEFT) / minutes.length;
  minutes.forEach((minute, index) => {
    const x = LEFT + band * index;
    const text = `${clock.format(new Date(minute.startedAt))}: ${minute.events.toLocaleString()} events`;
    const group = drawn('g', { tabindex: 0, role: 'img', 'aria-label': text }, svg);
    drawn('rect', { class: 'hit', x, y: TOP, width: band, height }, group);
    if (minute.events > 0) {
      const size = Math.max((height * minute.events) / top, 2);
      const [width, y] = [band - 2, TOP + height - size];
      const round = Math.min(4, size, width / 2);
      drawn('path', {
        class: 'bar',
        d: `M${x + 1},${y + size}v${round - size}q0,${-round} ${round},${-round}h${width - 2 * round}`
          + `q${round},0 ${round},${round}v${size - round}z`,
      }, group);
    }
    ['pointerenter', 'focus'].forEach((event) => group.addEventListener(event, () => {
      element('tip').textContent = text;
    }));
    if (index % 15 === 0) {
      drawn('text', { x, y: HEIGHT - 6 }, svg).textContent = clock.format(new Date(minute.startedAt));
    }
  });
  return svg;
}

function show(board) {
  const count = (minutes) => minutes.reduce((sum, minute) => sum + minute.events, 0).toLocaleString();
  const latest = board.latestEventAt;
  element('age').textContent = latest === undefined ? 'No events' : age(board.ageSeconds);
  element('latest').textContent = latest === undefined
    ? 'None arrived in the last hour.' : `Newest event: ${new Date(latest).toLocaleTimeString()}`;
  element('recent').textContent = count(board.minutes.slice(-5));
  element('total').textContent = count(board.minutes);
  if (!element('chart').matches(':hover, :focus-within')) {
    element('chart').replaceChildren(chart(board.minutes));
  }
  element('rows').replaceChildren(...board.minutes.toReversed().map((minute) => {
    const row = document.createElement('tr');
    [clock.format(new Date(minute.startedAt)), minute.events.toLocaleString()].forEach((text) => {
      row.append(Object.assign(document.createElement('td'), { textContent: text }));
    });
    return row;
  }));
}

function tell(problem) {
  element('problem').hidden = problem === undefined;
  element('problem').textContent = problem ?? '';
  document.querySelectorAll('.tiles, .card').forEach((part) => part.classList.toggle('is-stale', problem !== undefined));
}

async function refresh() {
  const { value } = element('dataset');
  try {
    const board = await read(value);
    if (value === element('dataset').value) {
      show(board);
      tell();
    }
  } catch (error) {
    tell(error.message);
  }
}

async function run() {
  await refresh();
  setTimeout(run, REFRESH_MILLISECONDS);
}

try {
  settings = await (await fetch('settings')).json();
  await start();
  element('dataset').replaceChildren(...settings.datasets.map((name) => new Option(name)));
  element('dataset').addEventListener('change', refresh);
  await run();
} catch (error) {
  tell(error.message);
}
