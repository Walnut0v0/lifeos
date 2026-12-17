"""Independent desktop OAuth; read-only Sheets transport. No Android credentials."""
import base64
import ctypes
from email.utils import parsedate_to_datetime
import hashlib
from http.server import HTTPServer, BaseHTTPRequestHandler
import json
import secrets
import time
from urllib.parse import urlencode, urlparse, parse_qs
from urllib.error import HTTPError
from urllib.request import Request, build_opener, HTTPRedirectHandler, ProxyHandler
import re
import webbrowser
from .platform import atomic, read

SCOPE = 'https://www.googleapis.com/auth/spreadsheets.readonly'
EXPLICIT_PROXY = None


class AuthorizationRequired(Exception):
    """Google rejected the stored refresh grant, or it has not been saved yet."""


def rejected_refresh_grant(error):
    if error.code != 400:
        return False
    try:
        payload = json.loads(error.read(4096))
        return isinstance(payload, dict) and payload.get('error') == 'invalid_grant'
    except (OSError, ValueError):
        return False


def configure_proxy(url=None):
    """Optional user-selected local proxy; never changes OS proxy/bypass settings."""
    global EXPLICIT_PROXY
    if url is not None:
        parsed = urlparse(url)
        if (parsed.scheme != 'http' or parsed.hostname not in ('127.0.0.1', 'localhost') or
                not parsed.port or parsed.username or parsed.password or parsed.path not in ('', '/') or parsed.query or parsed.fragment):
            raise ValueError('LOCAL_PROXY_REQUIRED')
    EXPLICIT_PROXY = url


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, *_):
        raise ValueError('REDIRECT_REJECTED')


def trusted_date(value):
    """Only use an explicit UTC Date from the existing HTTPS response."""
    try:
        date = parsedate_to_datetime(value)
        if date is not None and date.utcoffset() is not None and date.utcoffset().total_seconds() == 0:
            return date.timestamp()
    except (TypeError, ValueError, OverflowError, OSError, AttributeError):
        pass
    return None


def request(url, data=None, token=None, on_date=None):
    if urlparse(url).scheme != 'https' or urlparse(url).netloc not in ('oauth2.googleapis.com', 'sheets.googleapis.com'):
        raise ValueError('ENDPOINT')
    headers = {'Accept': 'application/json'}
    if token:
        headers['Authorization'] = 'Bearer '+token
    payload = urlencode(data).encode() if data is not None else None
    req = Request(url, data=payload, headers=headers)
    handlers = [NoRedirect]
    if EXPLICIT_PROXY:
        # Request.set_proxy uses HTTPS CONNECT; ProxyHandler({}) avoids OS bypass rules.
        req.add_unredirected_header('Host', urlparse(url).netloc)
        req.set_proxy(urlparse(EXPLICIT_PROXY).netloc, 'http')
        handlers.append(ProxyHandler({}))
    with build_opener(*handlers).open(req, timeout=10) as response:
        body = response.read(262145)
        if len(body) > 262144:
            raise ValueError('BODY_TOO_LARGE')
        result = json.loads(body)
        if on_date is not None:
            on_date(trusted_date(response.headers.get('Date')))
        return result


class Blob(ctypes.Structure):
    _fields_ = [('size', ctypes.c_uint32), ('data', ctypes.POINTER(ctypes.c_ubyte))]


def protect(value, decrypt=False):
    buf = ctypes.create_string_buffer(value)
    source = Blob(len(value), ctypes.cast(buf, ctypes.POINTER(ctypes.c_ubyte)))
    target = Blob()
    fn = ctypes.windll.crypt32.CryptUnprotectData if decrypt else ctypes.windll.crypt32.CryptProtectData
    if not fn(ctypes.byref(source), None, None, None, None, 1, ctypes.byref(target)):
        raise OSError('CREDENTIAL_STORE_FAILED')
    try:
        return ctypes.string_at(target.data, target.size)
    finally:
        ctypes.windll.kernel32.LocalFree(ctypes.cast(target.data, ctypes.c_void_p))


class OAuth:
    def __init__(self, client_path, credential_path):
        client = read(client_path)['installed']
        self.client = {k: client[k] for k in ('client_id', 'client_secret')}
        self.path = credential_path
        self.cached_access = None
        self.access_until = 0

    def save(self, value):
        atomic(self.path, {'dpapi': base64.b64encode(protect(json.dumps(value).encode())).decode()})

    def load(self):
        return json.loads(protect(base64.b64decode(read(self.path)['dpapi']), True))

    def login(self, open_url=None):
        state, verifier = secrets.token_urlsafe(32), secrets.token_urlsafe(64)
        challenge = base64.urlsafe_b64encode(hashlib.sha256(verifier.encode()).digest()).rstrip(b'=').decode()
        result = {}
        class Callback(BaseHTTPRequestHandler):
            def log_message(self, *_):
                pass
            def do_GET(self):
                parsed = urlparse(self.path)
                query = parse_qs(parsed.query)
                ok = parsed.path == '/callback' and query.get('state') == [state] and len(query.get('code', [])) == 1
                if ok:
                    result['code'] = query['code'][0]
                self.send_response(200 if ok else 400)
                self.end_headers()
                self.wfile.write(b'LifeOS authorization received. You may close this tab.' if ok else b'Invalid callback.')
        server = HTTPServer(('127.0.0.1', 0), Callback)
        redirect = f'http://127.0.0.1:{server.server_port}/callback'
        url = 'https://accounts.google.com/o/oauth2/v2/auth?'+urlencode(dict(
            client_id=self.client['client_id'], redirect_uri=redirect, response_type='code', scope=SCOPE,
            access_type='offline', prompt='consent', state=state, code_challenge=challenge, code_challenge_method='S256'))
        try:
            (open_url or webbrowser.open)(url)
            deadline = time.monotonic()+180
            server.timeout = 1
            while not result and time.monotonic() < deadline:
                server.handle_request()
        finally:
            server.server_close()
        if not result:
            raise ValueError('AUTH_CANCELLED_OR_TIMEOUT')
        tokens = request('https://oauth2.googleapis.com/token', dict(self.client, code=result['code'],
            code_verifier=verifier, redirect_uri=redirect, grant_type='authorization_code'))
        if tokens.get('scope', SCOPE) != SCOPE or not tokens.get('refresh_token'):
            raise ValueError('UNEXPECTED_SCOPE_OR_NO_REFRESH_TOKEN')
        self.save(tokens)

    def access_token(self):
        if self.cached_access and time.monotonic() < self.access_until:
            return self.cached_access
        if not self.path.is_file():
            raise AuthorizationRequired()
        stored = self.load()
        try:
            tokens = request('https://oauth2.googleapis.com/token', dict(self.client,
                refresh_token=stored['refresh_token'], grant_type='refresh_token'))
        except HTTPError as error:
            with error:
                if rejected_refresh_grant(error):
                    raise AuthorizationRequired() from None
            raise
        if tokens.get('scope', SCOPE) != SCOPE:
            raise ValueError('SCOPE')
        self.cached_access = tokens['access_token']
        self.access_until = time.monotonic()+max(0, min(3600, int(tokens.get('expires_in', 3600)))-60)
        return self.cached_access


def parse_values(payload):
    ranges = payload['valueRanges']
    if len(ranges) != 2:
        raise ValueError('RANGES')
    plan, modes = [json.loads(value['values'][0][0]) for value in ranges]
    if type(modes.get('schema_version')) is not int or modes['schema_version'] != 1 or not isinstance(modes.get('modes'), list) or len(modes['modes']) > 128:
        raise ValueError('MODES')
    ids = [row['mode_id'] for row in modes['modes']]
    if any(not isinstance(v, str) or not re.fullmatch(r'[A-Za-z0-9_.-]{1,40}', v) for v in ids) or len(set(ids)) != len(ids):
        raise ValueError('MODE_IDS')
    return plan, set(ids) | {'focus', 'free'}


class SheetsSource:
    def __init__(self, spreadsheet_id, oauth, transport=None):
        if not re.fullmatch(r'[A-Za-z0-9_-]{10,150}', spreadsheet_id):
            raise ValueError('SHEET_ID')
        self.url = f'https://sheets.googleapis.com/v4/spreadsheets/{spreadsheet_id}/values:batchGet?'+urlencode([
            ('ranges', "'Schedule'!A2"), ('ranges', "'Focus Modes'!A2"), ('valueRenderOption', 'UNFORMATTED_VALUE')])
        self.oauth, self.transport = oauth, transport
        self.server_time = None

    def _record_time(self, value):
        self.server_time = value

    def fetch(self):
        self.server_time = None
        token = self.oauth.access_token()
        if self.transport is not None:
            return parse_values(self.transport(self.url, token=token))
        return parse_values(request(self.url, token=token, on_date=self._record_time))
