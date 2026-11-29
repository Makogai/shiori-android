// AniKoto 1, a media source for Shiori (mediaApi 1). Ported from Spyou/zangetsu-providers providers/anikoto.js v1.0.9 (MIT, (c) Spyou).
"use strict";
var __mediaExtension = (() => {
  var __defProp = Object.defineProperty;
  var __getOwnPropDesc = Object.getOwnPropertyDescriptor;
  var __getOwnPropNames = Object.getOwnPropertyNames;
  var __hasOwnProp = Object.prototype.hasOwnProperty;
  var __export = (target, all) => {
    for (var name in all)
      __defProp(target, name, { get: all[name], enumerable: true });
  };
  var __copyProps = (to, from, except, desc) => {
    if (from && typeof from === "object" || typeof from === "function") {
      for (let key of __getOwnPropNames(from))
        if (!__hasOwnProp.call(to, key) && key !== except)
          __defProp(to, key, { get: () => from[key], enumerable: !(desc = __getOwnPropDesc(from, key)) || desc.enumerable });
    }
    return to;
  };
  var __toCommonJS = (mod) => __copyProps(__defProp({}, "__esModule", { value: true }), mod);

  // src/en/anikoto/index.ts
  var index_exports = {};
  __export(index_exports, {
    default: () => index_default
  });

  // sdk/src/url.ts
  var QUERY_COMPONENT_ENCODE_SET = " !\"#$&'(),/:;<=>?@[]\\^`{|}~";
  var QUERY_COMPONENT_REENCODE_SET = ` "'<>#&=`;
  var PATH_SEGMENT_ENCODE_SET = ' "<>^`{}|/\\?#';
  var FRAGMENT_ENCODE_SET = "";
  function hex(byte) {
    return "%" + byte.toString(16).toUpperCase().padStart(2, "0");
  }
  function utf8(codePoint) {
    if (codePoint < 128) return [codePoint];
    if (codePoint < 2048) return [192 | codePoint >> 6, 128 | codePoint & 63];
    if (codePoint < 65536) {
      return [224 | codePoint >> 12, 128 | codePoint >> 6 & 63, 128 | codePoint & 63];
    }
    return [
      240 | codePoint >> 18,
      128 | codePoint >> 12 & 63,
      128 | codePoint >> 6 & 63,
      128 | codePoint & 63
    ];
  }
  function canonicalize(input, encodeSet, options = {}) {
    const { alreadyEncoded = false, plusIsSpace = false } = options;
    let out = "";
    for (let i = 0; i < input.length; ) {
      const codePoint = input.codePointAt(i);
      const char = String.fromCodePoint(codePoint);
      i += char.length;
      if (alreadyEncoded && (codePoint === 9 || codePoint === 10 || codePoint === 12 || codePoint === 13)) {
        continue;
      }
      if (codePoint === 43 && plusIsSpace) {
        out += alreadyEncoded ? "+" : "%2B";
      } else if (codePoint < 32 || codePoint === 127 || codePoint >= 128 || encodeSet.includes(char) || codePoint === 37 && (!alreadyEncoded || !/^%[0-9a-fA-F]{2}/.test(input.slice(i - 1, i + 2)))) {
        out += utf8(codePoint).map(hex).join("");
      } else {
        out += char;
      }
    }
    return out;
  }
  function percentDecode(input) {
    try {
      return decodeURIComponent(input.replace(/\+/g, "%2B"));
    } catch {
      return input;
    }
  }
  var HttpUrl = class _HttpUrl {
    constructor(scheme, host2, port, encodedSegments, query, fragment) {
      this.scheme = scheme;
      this.host = host2;
      this.port = port;
      this.encodedSegments = encodedSegments;
      this.query = query;
      this.fragment = fragment;
    }
    /** Parses an absolute http(s) URL, or returns null. */
    static parse(url) {
      const match = /^(https?):\/\/([^/?#:]+)(?::(\d+))?([^?#]*)(?:\?([^#]*))?(?:#(.*))?$/i.exec(url.trim());
      if (!match) return null;
      const [, scheme, host2, port, path, query, fragment] = match;
      const segments = (path || "/").replace(/^\//, "").split("/");
      const pairs = query === void 0 ? null : query === "" ? [] : query.split("&").map((part) => {
        const index = part.indexOf("=");
        return index < 0 ? [part, null] : [part.slice(0, index), part.slice(index + 1)];
      });
      return new _HttpUrl(
        scheme.toLowerCase(),
        host2.toLowerCase(),
        port ? Number(port) : null,
        segments,
        pairs,
        fragment === void 0 ? null : percentDecode(fragment)
      );
    }
    static get(url) {
      const parsed = _HttpUrl.parse(url);
      if (!parsed) throw new Error(`Invalid URL: ${url}`);
      return parsed;
    }
    get encodedPath() {
      return "/" + this.encodedSegments.join("/");
    }
    get pathSegments() {
      return this.encodedSegments.map(percentDecode);
    }
    get encodedQuery() {
      if (this.query === null) return null;
      return this.query.map(([name, value]) => value === null ? name : `${name}=${value}`).join("&");
    }
    queryParameter(name) {
      const pair = this.query?.find(([key]) => percentDecode(key) === name);
      return pair?.[1] == null ? null : percentDecode(pair[1]);
    }
    newBuilder() {
      return new HttpUrlBuilder(
        this.scheme,
        this.host,
        this.port,
        [...this.encodedSegments],
        this.query ? this.query.map(([name, value]) => [name, value]) : null,
        this.fragment
      );
    }
    /** Resolves `link` against this URL, as a browser does for an `href`. */
    resolve(link) {
      if (/^[a-z][a-z0-9+.-]*:/i.test(link)) return _HttpUrl.parse(link);
      if (link.startsWith("//")) return _HttpUrl.parse(`${this.scheme}:${link}`);
      const origin = `${this.scheme}://${this.host}${this.port ? `:${this.port}` : ""}`;
      if (link.startsWith("/")) return _HttpUrl.parse(origin + link);
      if (link.startsWith("?")) return _HttpUrl.parse(origin + this.encodedPath + link);
      const base = this.encodedPath.replace(/[^/]*$/, "");
      return _HttpUrl.parse(origin + base + link);
    }
    toString() {
      let url = `${this.scheme}://${this.host}`;
      if (this.port !== null && !(this.scheme === "https" && this.port === 443) && !(this.scheme === "http" && this.port === 80)) {
        url += `:${this.port}`;
      }
      url += this.encodedPath;
      const query = this.encodedQuery;
      if (query !== null) url += `?${query}`;
      if (this.fragment !== null) url += `#${canonicalize(this.fragment, FRAGMENT_ENCODE_SET)}`;
      return url;
    }
    toJSON() {
      return this.toString();
    }
  };
  var HttpUrlBuilder = class {
    constructor(scheme, host2, port, segments, query, fragmentValue) {
      this.scheme = scheme;
      this.host = host2;
      this.port = port;
      this.segments = segments;
      this.query = query;
      this.fragmentValue = fragmentValue;
    }
    addQueryParameter(name, value) {
      (this.query ?? (this.query = [])).push([
        canonicalize(name, QUERY_COMPONENT_ENCODE_SET, { plusIsSpace: true }),
        value === null ? null : canonicalize(value, QUERY_COMPONENT_ENCODE_SET, { plusIsSpace: true })
      ]);
      return this;
    }
    addEncodedQueryParameter(name, value) {
      (this.query ?? (this.query = [])).push([
        canonicalize(name, QUERY_COMPONENT_REENCODE_SET, { alreadyEncoded: true, plusIsSpace: true }),
        value === null ? null : canonicalize(value, QUERY_COMPONENT_REENCODE_SET, { alreadyEncoded: true, plusIsSpace: true })
      ]);
      return this;
    }
    setQueryParameter(name, value) {
      this.removeAllQueryParameters(name);
      return this.addQueryParameter(name, value);
    }
    removeAllQueryParameters(name) {
      const encoded = canonicalize(name, QUERY_COMPONENT_ENCODE_SET, { plusIsSpace: true });
      if (this.query) this.query = this.query.filter(([key]) => key !== encoded);
      return this;
    }
    addPathSegment(segment) {
      return this.pushSegment(canonicalize(segment, PATH_SEGMENT_ENCODE_SET));
    }
    /** Adds `/`-separated segments, encoding each. */
    addPathSegments(segments) {
      for (const segment of segments.split("/")) this.addPathSegment(segment);
      return this;
    }
    /** Replaces the path segment at `index`. */
    setPathSegment(index, segment) {
      if (index < 0 || index >= this.segments.length) throw new RangeError(`No path segment ${index} in /${this.segments.join("/")}`);
      this.segments[index] = canonicalize(segment, PATH_SEGMENT_ENCODE_SET);
      return this;
    }
    pushSegment(encoded) {
      if (this.segments.length === 1 && this.segments[0] === "") {
        this.segments[0] = encoded;
      } else if (this.segments[this.segments.length - 1] === "") {
        this.segments[this.segments.length - 1] = encoded;
      } else {
        this.segments.push(encoded);
      }
      return this;
    }
    fragment(fragment) {
      this.fragmentValue = fragment;
      return this;
    }
    build() {
      const port = this.port === null ? "" : `:${this.port}`;
      const query = this.query === null ? "" : "?" + this.query.map(([n, v]) => v === null ? n : `${n}=${v}`).join("&");
      const fragment = this.fragmentValue === null ? "" : `#${this.fragmentValue}`;
      return HttpUrl.get(`${this.scheme}://${this.host}${port}/${this.segments.join("/")}${query}${fragment}`);
    }
  };

  // sdk/src/host.ts
  function host() {
    if (typeof __host === "undefined") {
      throw new Error("The tachiyomi-ios host API is not available here");
    }
    return __host;
  }

  // sdk/src/html.ts
  var Element = class _Element {
    constructor(native) {
      this.native = native;
    }
    select(css) {
      return Elements.wrap(this.native.select(css).map((element) => new _Element(element)));
    }
    selectFirst(css) {
      const found = this.native.selectFirst(css);
      return found ? new _Element(found) : null;
    }
    /**
     * The first match, or an error naming the selector and page. Mirrors Jsoup's `expectFirst`;
     * use it where upstream writes `selectFirst(css)!!`, so a layout change says what broke.
     */
    expectFirst(css) {
      const found = this.selectFirst(css);
      if (!found) throw new SelectorError(css, this.native.location());
      return found;
    }
    /** Normalised text of the element and its children. */
    text() {
      return this.native.text();
    }
    ownText() {
      return this.native.ownText();
    }
    wholeText() {
      return this.native.wholeText();
    }
    html() {
      return this.native.html();
    }
    outerHtml() {
      return this.native.outerHtml();
    }
    /** Attribute value, or "" when absent. `abs:` resolves URLs against the document location. */
    attr(name) {
      if (name.toLowerCase().startsWith("abs:")) return this.absUrl(name.slice(4));
      return this.native.attr(name);
    }
    hasAttr(name) {
      return this.native.hasAttr(name);
    }
    /**
     * The attribute as an absolute URL, or "" when absent. Jsoup ignores surrounding whitespace
     * (`data-src="\n  https://…"` is common); SwiftSoup's Foundation URLs do not, so the SDK
     * retries with the trimmed value.
     */
    absUrl(name) {
      const resolved = this.native.absUrl(name);
      if (resolved !== "") return resolved;
      const raw = this.native.attr(name).replace(/[\t\n\r]/g, "").trim();
      if (raw === "") return "";
      const absolute = HttpUrl.parse(raw);
      if (absolute) return absolute.toString();
      return HttpUrl.parse(this.native.location())?.resolve(raw)?.toString() ?? "";
    }
    tagName() {
      return this.native.tagName();
    }
    id() {
      return this.native.id();
    }
    className() {
      return this.native.attr("class");
    }
    hasClass(name) {
      return this.native.hasClass(name);
    }
    /** Contents of `<script>` and `<style>` elements. */
    data() {
      return this.native.data();
    }
    val() {
      return this.native.val();
    }
    hasText() {
      return this.text().trim().length > 0;
    }
    parent() {
      const parent = this.native.parent();
      return parent ? new _Element(parent) : null;
    }
    children() {
      return Elements.wrap(this.native.children().map((element) => new _Element(element)));
    }
    nextElementSibling() {
      const next = this.native.nextElementSibling();
      return next ? new _Element(next) : null;
    }
    previousElementSibling() {
      const previous = this.native.previousElementSibling();
      return previous ? new _Element(previous) : null;
    }
  };
  var SelectorError = class extends Error {
    constructor(selector, location) {
      super(`Selector '${selector}' matched 0 nodes on ${location || "the parsed HTML"}`);
      this.selector = selector;
      this.location = location;
      this.name = "SelectorError";
    }
  };
  var Document = class extends Element {
    location() {
      return this.native.location();
    }
  };
  var Elements = class _Elements extends Array {
    static wrap(items) {
      const elements = new _Elements();
      elements.push(...items);
      return elements;
    }
    /** Combined text, space-separated. */
    text() {
      return this.map((element) => element.text()).filter((text2) => text2.length > 0).join(" ");
    }
    html() {
      return this.map((element) => element.html()).join("\n");
    }
    /** The attribute of the first element that has it. */
    attr(name) {
      for (const element of this) {
        if (element.hasAttr(name.replace(/^abs:/, ""))) return element.attr(name);
      }
      return "";
    }
    hasText() {
      return this.some((element) => element.hasText());
    }
    eachText() {
      return this.map((element) => element.text()).filter((text2) => text2.length > 0);
    }
    /** The first element, or an error naming the selector that found nothing. */
    expectFirst(css = "(selection)") {
      const found = this[0];
      if (!found) throw new SelectorError(css, "");
      return found;
    }
    first() {
      return this[0] ?? null;
    }
    last() {
      return this[this.length - 1] ?? null;
    }
    isEmpty() {
      return this.length === 0;
    }
    isNotEmpty() {
      return this.length > 0;
    }
    select(css) {
      return _Elements.wrap(this.flatMap((element) => [...element.select(css)]));
    }
  };
  function parseHtml(html, baseUri = "") {
    return new Document(host().parseHtml(html, baseUri));
  }

  // sdk/src/http.ts
  var _Fetch = class _Fetch {
    constructor(kind, initiator) {
      this.kind = kind;
      this.initiator = initiator;
    }
    /** The same request, made from the page at `url`. */
    from(url) {
      return new _Fetch(this.kind, url.toString());
    }
  };
  _Fetch.DOCUMENT = new _Fetch("document", null);
  _Fetch.XHR = new _Fetch("xhr", null);
  _Fetch.IMAGE = new _Fetch("image", null);
  var Fetch = _Fetch;
  var Response = class {
    constructor(code, url, headerMap, body) {
      this.code = code;
      this.url = url;
      this.headerMap = headerMap;
      this.body = body;
    }
    get isSuccessful() {
      return this.code >= 200 && this.code < 300;
    }
    header(name) {
      return this.headerMap[name.toLowerCase()] ?? null;
    }
    /** Parses the body as HTML; relative links resolve against the final URL. */
    asJsoup() {
      return parseHtml(this.body, this.url);
    }
    /** Parses the body as JSON. A failure names the URL and shows the start of the body. */
    parseAs() {
      try {
        return JSON.parse(this.body);
      } catch (error) {
        const preview = this.body.slice(0, 200).replace(/\s+/g, " ");
        throw new Error(`JSON parse failed at ${this.url} (HTTP ${this.code}): ${error.message}; body starts: ${preview}`);
      }
    }
  };
  var HttpError = class extends Error {
    constructor(message) {
      super(message);
      this.name = "HttpError";
    }
  };

  // sdk/media/prelude.ts
  function prelude() {
    const g = globalThis;
    if (typeof g.fetch !== "function" || typeof g.unpackJs !== "function") {
      throw new Error("The media prelude is not loaded here (media sources run after media-prelude.js)");
    }
    return g;
  }

  // sdk/media/http.ts
  var MediaClient = class {
    constructor(defaultHeaders = () => ({})) {
      this.defaultHeaders = defaultHeaders;
    }
    get(url, options = {}) {
      return this.request("GET", url, null, options);
    }
    post(url, body, options = {}) {
      return this.request("POST", url, body, options);
    }
    async request(method, url, body, options = {}) {
      const headers = { ...this.defaultHeaders(), ...options.headers ?? {} };
      if (options.referer) headers.Referer = options.referer;
      if (options.xhr) headers["X-Requested-With"] = "XMLHttpRequest";
      if (body && !Object.keys(headers).some((name) => name.toLowerCase() === "content-type")) headers["Content-Type"] = body.contentType;
      const response = await prelude().fetch(url, {
        method,
        headers,
        body: body?.content ?? null,
        timeoutMs: options.timeoutMs,
        followRedirects: options.followRedirects
      });
      if ((options.ensureSuccess ?? true) && !response.ok) throw new HttpError(`HTTP ${response.status} (${method} ${url})`);
      return new Response(response.status, response.url, response.headers, response.body);
    }
    /** The body as text, or "" on any failure except a Cloudflare/captcha check (which propagates). */
    async text(url, options = {}) {
      try {
        return (await this.get(url, { ensureSuccess: false, ...options })).body;
      } catch (error) {
        if (error.name === "ChallengeError") throw error;
        return "";
      }
    }
    /** The body parsed as JSON, or null on any failure except a Cloudflare/captcha check. */
    async json(url, options = {}) {
      const text2 = await this.text(url, options);
      try {
        return JSON.parse(text2 || "null");
      } catch {
        return null;
      }
    }
  };

  // sdk/media/runtime.ts
  var MEDIA_API = 1;
  function defineMediaExtension(source) {
    return {
      mediaApi: MEDIA_API,
      source,
      getInfo: () => source.getInfo(),
      getHome: (options) => source.getHome(options),
      getHomePage: (rowId, page, options) => source.getHomePage(rowId, page, options),
      search: (query, page, options) => source.search(String(query ?? ""), Number(page) || 1, options),
      getDetail: (url, options) => source.getDetail(String(url), options),
      getEpisodes: (url, options) => source.getEpisodes(String(url), options),
      getVideoSources: (episodeUrl2, options) => source.getVideoSources(String(episodeUrl2), options),
      getSettings: () => source.getSettings()
    };
  }

  // sdk/media/source.ts
  var MediaSource = class {
    constructor() {
      this.type = "anime";
      /** Shown to users; the build fills it from extension.json when left as is. */
      this.version = "1.0.0";
      this.client = new MediaClient(() => this.headers());
    }
    /** Headers sent with every request through `client`. */
    headers() {
      return {};
    }
    /** The base URL: the `baseUrl` setting when the user set one, else `defaultBaseUrl`. */
    get baseUrl() {
      const override = String(this.setting("baseUrl", "") ?? "").trim().replace(/\/+$/, "");
      return /^https?:\/\/[^/]+/.test(override) ? override : this.defaultBaseUrl;
    }
    /** What items carry as `sourceId`. */
    get sourceId() {
      try {
        return String(prelude().__SOURCE_ID || this.id);
      } catch {
        return this.id;
      }
    }
    /** A setting's value from `__settings[__SOURCE_ID]`, or `fallback`. */
    setting(key, fallback) {
      try {
        const bag = prelude().__settings?.[this.sourceId];
        const value = bag?.[key];
        return value === void 0 || value === null ? fallback : value;
      } catch {
        return fallback;
      }
    }
    getInfo() {
      return { name: this.name, lang: this.lang, baseUrl: this.baseUrl, logo: null, type: this.type, version: this.version };
    }
    getHome(_options) {
      return Promise.resolve([]);
    }
    getHomePage(_rowId, _page, _options) {
      return Promise.resolve([]);
    }
    async getEpisodes(url, options) {
      return (await this.getDetail(url, options)).episodes;
    }
    getSettings() {
      return [];
    }
  };

  // sdk/src/crypto.ts
  var MD5_K = Array.from({ length: 64 }, (_, i) => Math.floor(Math.abs(Math.sin(i + 1)) * 2 ** 32) >>> 0);
  var SBOX = new Uint8Array(256);
  var INV_SBOX = new Uint8Array(256);
  (() => {
    let p = 1;
    let q = 1;
    do {
      p = p ^ p << 1 & 255 ^ (p & 128 ? 27 : 0);
      q ^= q << 1;
      q ^= q << 2;
      q ^= q << 4;
      q &= 255;
      if (q & 128) q ^= 9;
      const x = q ^ (q << 1 | q >> 7) ^ (q << 2 | q >> 6) ^ (q << 3 | q >> 5) ^ (q << 4 | q >> 4);
      SBOX[p] = (x ^ 99) & 255;
    } while (p !== 1);
    SBOX[0] = 99;
    for (let i = 0; i < 256; i++) INV_SBOX[SBOX[i]] = i;
  })();

  // src/en/anikoto/api.ts
  var UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36";
  var API = "https://anikotoapi.site";
  var MAPPER = "https://mapper.nekostream.site/api/mal/";
  var searchUrl = (site, query, page) => `${site}/filter?keyword=${encodeURIComponent(query)}&page=${page || 1}`;
  var homeUrl = (site) => `${site}/home`;
  var watchUrl = (site, slug) => `${site}/watch/${encodeURIComponent(slug)}`;
  var recentUrl = (page) => `${API}/recent-anime?page=${page}&per_page=24`;
  var episodeListUrl = (site, animeId) => `${site}/ajax/episode/list/${animeId}`;
  var serverListUrl = (site, serverIds) => `${site}/ajax/server/list?servers=${encodeURIComponent(serverIds)}`;
  var serverUrl = (site, linkId) => `${site}/ajax/server?get=${encodeURIComponent(linkId)}`;
  function episodeUrl(category, serverIds, sub, dub, number, token) {
    return `anikoto://${category}/${encodeURIComponent(serverIds)}/${sub ? 1 : 0}${dub ? 1 : 0}/${number}${token ? `/${token}` : ""}`;
  }
  function parseEpisodeUrl(url) {
    const parts = String(url).replace("anikoto://", "").split("/");
    return {
      category: parts[0] === "dub" ? "dub" : "sub",
      serverIds: parts[1] ? decodeURIComponent(parts[1]) : "",
      token: parts[4] && parts[5] && parts[6] ? `${parts[4]}/${parts[5]}/${parts[6]}` : null
    };
  }
  function pageHeaders(referer, xhr = false) {
    return { "User-Agent": UA, Referer: referer, ...xhr ? { "X-Requested-With": "XMLHttpRequest" } : {} };
  }

  // src/en/anikoto/keys.ts
  var MEGA_AES_KEY = "i?LMTAx0Q6,:}50U";
  var MEGA_AES_IV = "W0;27ToaUpl_P%'c";

  // src/en/anikoto/extractors/skew.ts
  function packSkew(playing, sibling) {
    if (!playing || !sibling) return null;
    let skew = null;
    let after = null;
    if (typeof playing.intro?.end === "number" && typeof sibling.intro?.end === "number") {
      skew = playing.intro.end - sibling.intro.end;
      after = sibling.intro.end;
    } else if (typeof playing.outro?.start === "number" && typeof sibling.outro?.start === "number") {
      skew = playing.outro.start - sibling.outro.start;
      if (typeof sibling.intro?.end === "number") after = sibling.intro.end;
    }
    if (skew === null || Math.abs(skew) < 5 || Math.abs(skew) > 45) return null;
    return { seconds: skew, afterSeconds: after ?? 0 };
  }

  // src/en/anikoto/extractors/megaplay.ts
  var PLAYER_HOST = /^https?:\/\/(?:[a-z0-9-]+\.)?(?:vidtube\.[a-z]+|megaplay\.[a-z]+|vidwish\.[a-z]+)/i;
  function sourcesUrl(base, dataId, type) {
    const path = /(?:megaplay|vidwish)\.[a-z]+/i.test(base) ? "/stream/getSourcesNew" : "/stream/getSources";
    return `${base}${path}?id=${dataId}&type=${type}`;
  }
  var cutOf = (embed) => /\/(sub|hsub|dub)\/?(?:[?#]|$)/i.exec(embed)?.[1] ?? null;
  var siblingEmbed = (embed) => embed.replace(/\/(dub|sub)(?=\/?($|\?))/i, (_, cut) => `/${cut.toLowerCase() === "dub" ? "sub" : "dub"}`);
  function paddedHex(value, length) {
    const bytes = new Array(length).fill(0);
    for (let i = 0; i < value.length && i < length; i++) bytes[i] = value.charCodeAt(i) & 255;
    return prelude().bytesToHex(bytes);
  }
  var fileOf = (sources2) => (Array.isArray(sources2) ? sources2[0]?.file : sources2?.file) ?? null;
  async function fileFromSources(json) {
    const plain = fileOf(json?.sources);
    if (plain) return plain;
    if (!json?.enc) return null;
    try {
      const decrypted = await prelude().aesDecrypt({ mode: "cbc", keyHex: paddedHex(MEGA_AES_KEY, 32), ivHex: paddedHex(MEGA_AES_IV, 16), dataB64: json.enc });
      const inner = JSON.parse(decrypted);
      return inner?.file ?? fileOf(inner?.sources);
    } catch {
      return null;
    }
  }
  function subtitlesFrom(tracks) {
    const out = [];
    for (const track of tracks ?? []) {
      if (!track?.file) continue;
      if (track.kind && track.kind !== "captions" && track.kind !== "subtitles") continue;
      out.push({ url: track.file, lang: track.label || "Sub", label: track.label || "Sub", format: /\.srt(\?|$)/i.test(track.file) ? "srt" : "vtt", default: Boolean(track.default) });
    }
    return out;
  }
  function encodeId(url) {
    return url.split("/").filter((segment) => /^[a-f0-9]{32}$/i.test(segment)).pop() ?? null;
  }
  async function sources(client, site, base, embed, type) {
    const page = (await client.get(embed, { headers: { "User-Agent": UA, Referer: `${site}/` }, ensureSuccess: false })).body;
    const dataId = /data-id="(\d+)"/.exec(page)?.[1];
    if (!dataId) throw new Error("AniKoto: no embed id");
    const response = await client.get(sourcesUrl(base, dataId, type), { headers: { "User-Agent": UA, Referer: embed, "X-Requested-With": "XMLHttpRequest" }, ensureSuccess: false });
    try {
      return JSON.parse(response.body || "null");
    } catch {
      throw new Error("AniKoto: bad getSources");
    }
  }
  async function extractPlayer(client, embed, site, category, label) {
    const base = /^(https?:\/\/[^/]+)/.exec(embed)?.[1] ?? "https://vidtube.site";
    const type = cutOf(embed) ?? category;
    const json = await sources(client, site, base, embed, type);
    const file = await fileFromSources(json);
    if (!file) throw new Error("AniKoto: no stream file");
    const subtitles = subtitlesFrom(json?.tracks);
    const source = { url: file, quality: "auto", container: /\.m3u8(\?|$)/i.test(file) ? "hls" : "mp4", headers: { "User-Agent": UA, Referer: `${base}/`, Origin: base }, kind: category, audioLang: category === "dub" ? "en" : "ja", label, subtitles };
    const videoId = encodeId(file);
    const subtitleId = subtitles.length ? encodeId(subtitles[0].url) : null;
    const sibling = siblingEmbed(embed);
    if (videoId && subtitleId && videoId !== subtitleId && sibling !== embed) {
      const other = await sources(client, site, base, sibling, cutOf(sibling) ?? (type === "dub" ? "sub" : "dub")).catch(() => null);
      const skew = packSkew(json, other);
      if (skew) {
        source.subtitleSkewSeconds = skew.seconds;
        source.subtitleSkewAfterSeconds = skew.afterSeconds;
      }
    }
    return [source];
  }

  // src/en/anikoto/parse.ts
  var text = (html) => prelude().htmlText(String(html ?? "")).trim();
  var year = (html) => /(19|20)\d{2}/.exec(html)?.[0] ?? null;
  var slugFromWatch = (href) => /\/watch\/([^/"?#]+)/.exec(String(href ?? ""))?.[1] ?? null;
  var watchHref = (chunk) => /href="([^"]*\/watch\/[^"]+)"/.exec(chunk)?.[1];
  var poster = (chunk) => (/<img[^>]+data-src="([^"]+)"/.exec(chunk) ?? /<img[^>]+src="([^"]+)"/.exec(chunk))?.[1] ?? null;
  function card(slug, title, cover, sourceId) {
    return { id: slug, title: text(title), url: slug, cover, type: "anime", sourceId };
  }
  function parseSearch(html, sourceId) {
    const out = [];
    const seen = /* @__PURE__ */ new Set();
    for (const chunk of html.split('<div class="item').slice(1)) {
      const slug = slugFromWatch(watchHref(chunk));
      if (!slug || seen.has(slug)) continue;
      const title = /class="name d-title"[^>]*>([^<]+)</.exec(chunk)?.[1] ?? /data-jp="([^"]+)"/.exec(chunk)?.[1];
      if (!title) continue;
      seen.add(slug);
      out.push(card(slug, title, poster(chunk), sourceId));
    }
    return out;
  }
  function apiCard(anime, sourceId) {
    if (!anime?.slug) return null;
    return { id: anime.slug, title: anime.title || anime.alternative || anime.slug, url: anime.slug, cover: anime.poster ?? null, type: "anime", sourceId, subCount: anime.is_sub ? 1 : 0, dubCount: 0 };
  }
  function sections(html) {
    const marks = ["hotest", "top-anime", "recent-update"].map((id) => ({ id, at: html.indexOf(`id="${id}"`) })).filter((mark) => mark.at >= 0).sort((a, b) => a.at - b.at);
    const out = {};
    marks.forEach((mark, index) => {
      out[mark.id] = html.substring(mark.at, index + 1 < marks.length ? marks[index + 1].at : mark.at + 3e4);
    });
    return out;
  }
  function spotlight(segment, sourceId) {
    const out = [];
    const seen = /* @__PURE__ */ new Set();
    for (const chunk of segment.split("swiper-slide item").slice(1)) {
      const slug = slugFromWatch(watchHref(chunk));
      if (!slug || seen.has(slug)) continue;
      const title = /class="title d-title"[^>]*>\s*([^<]+?)\s*</.exec(chunk)?.[1] ?? /data-jp="([^"]+)"/.exec(chunk)?.[1];
      if (!title) continue;
      const image = /background-image:\s*url\(([^)]+)\)/.exec(chunk)?.[1] ?? poster(chunk);
      seen.add(slug);
      out.push(card(slug, title, image ? image.replace(/^['"]|['"]$/g, "") : null, sourceId));
    }
    return out;
  }
  function gridCards(segment, sourceId) {
    const out = [];
    const seen = /* @__PURE__ */ new Set();
    for (const chunk of String(segment ?? "").split('class="item').slice(1)) {
      const slug = slugFromWatch(watchHref(chunk));
      if (!slug || seen.has(slug)) continue;
      const title = /class="(?:name|title)[^"]*d-title"[^>]*>\s*([^<]+?)\s*</.exec(chunk)?.[1] ?? /class="name"[^>]*>\s*([^<]+?)\s*</.exec(chunk)?.[1] ?? /data-jp="([^"]+)"/.exec(chunk)?.[1];
      if (!title) continue;
      seen.add(slug);
      out.push(card(slug, title, poster(chunk), sourceId));
    }
    return out;
  }
  function parseHome(html, sourceId) {
    const parts = sections(html);
    const rows = [];
    const spot = spotlight(parts.hotest ?? html, sourceId);
    if (spot.length) rows.push({ title: "Spotlight", items: spot });
    const top = gridCards(parts["top-anime"], sourceId);
    if (top.length) rows.push({ title: "Top Anime", items: top });
    const recent = gridCards(parts["recent-update"], sourceId);
    if (recent.length) rows.push({ title: "Recently Updated", id: "recently-updated", items: recent });
    return rows;
  }
  function cleanTitle(og) {
    return String(og ?? "").replace(/\s*[|-]\s*Anikoto.*$/i, "").replace(/^Watch\s+/i, "").replace(/^Anime\s+/i, "").replace(/\s+Anime\s+Online.*$/i, "").replace(/\s+Watch\s+Online.*$/i, "").replace(/\s+Online\s+(with|free)\b.*$/i, "").trim();
  }
  function genres(html) {
    const out = [];
    const link = /href="[^"]*\/genre\/[^"]*"[^>]*>([^<]+)</g;
    let m;
    while ((m = link.exec(html)) !== null && out.length < 8) {
      const value = text(m[1]);
      if (value) out.push(value);
    }
    return out;
  }
  function parseDetail(html, slug, sourceId) {
    const title = text(/<h1[^>]*class="[^"]*d-title[^"]*"[^>]*>([^<]+)<\/h1>/.exec(html)?.[1]) || cleanTitle(/og:title"\s+content="([^"]+)"/.exec(html)?.[1]) || slug;
    const detail = {
      id: slug,
      title,
      url: slug,
      cover: /og:image"\s+content="([^"]+)"/.exec(html)?.[1] ?? null,
      description: text(/class="synopsis[^"]*"[^>]*>([\s\S]*?)<\/div>/.exec(html)?.[1]),
      status: "unknown",
      genres: genres(html),
      studios: [],
      type: "anime",
      sourceId,
      episodes: [],
      year: year(html),
      malId: null,
      subCount: 0,
      dubCount: 0
    };
    return { detail, animeId: /data-id="(\d+)"/.exec(html)?.[1] ?? null };
  }
  function ajaxResult(body) {
    try {
      return JSON.parse(body || "null")?.result ?? null;
    } catch {
      return null;
    }
  }
  function parseEpisodes(listHtml, category) {
    const episodes = [];
    let sub = 0;
    let dub = 0;
    let mal = null;
    const anchor = /<a\b([^>]*\bdata-id="\d+"[^>]*)>/g;
    let m;
    while ((m = anchor.exec(listHtml)) !== null) {
      const attrs = m[1];
      const serverIds = /data-ids="([^"]+)"/.exec(attrs)?.[1];
      if (!serverIds) continue;
      const number = parseInt(/data-num="(\d+)"/.exec(attrs)?.[1] ?? "0", 10);
      const hasSub = /data-sub="(\d+)"/.exec(attrs)?.[1] === "1";
      const hasDub = /data-dub="(\d+)"/.exec(attrs)?.[1] === "1";
      if (!hasSub && !hasDub) continue;
      const epMal = /data-mal="(\d+)"/.exec(attrs)?.[1];
      const epSlug = /data-slug="([^"]+)"/.exec(attrs)?.[1];
      const epTs = /data-timestamp="(\d+)"/.exec(attrs)?.[1];
      const token = epMal && epSlug && epTs ? `${epMal}/${encodeURIComponent(epSlug)}/${epTs}` : null;
      mal ?? (mal = epMal ?? null);
      if (hasSub) sub++;
      if (hasDub) dub++;
      const initial = category === "dub" && hasDub || category === "sub" && !hasSub && hasDub ? "dub" : "sub";
      const title = /title="([^"]+)"/.exec(attrs)?.[1];
      episodes.push({ id: `${category}:${number}`, number, title: title ? text(title) : `Episode ${number}`, url: episodeUrl(initial, serverIds, hasSub, hasDub, number, token) });
    }
    return { episodes, sub, dub, malId: mal ? parseInt(mal, 10) : null };
  }
  function parseServers(html) {
    const servers = [];
    const group = /data-type="(\w+)"([\s\S]*?)(?=data-type="|$)/g;
    let g;
    while ((g = group.exec(html)) !== null) {
      const link = /data-link-id="([^"]+)"[^>]*>([^<]*)</g;
      let l;
      while ((l = link.exec(g[2])) !== null) servers.push({ type: g[1], linkId: l[1], name: (l[2] || "").trim() });
    }
    return servers;
  }
  function serverRank(name) {
    const n = name.toLowerCase();
    if (n.includes("vidplay")) return 0;
    if (n.includes("vidstream")) return 1;
    if (n.includes("hd")) return 2;
    if (n.includes("vidcloud")) return 3;
    return 5;
  }
  function mapperServers(json, category) {
    const out = [];
    for (const [name, entry] of Object.entries(json ?? {})) {
      if (name === "status" || !entry || typeof entry !== "object") continue;
      const bucket = entry[category];
      if (bucket?.url) out.push({ type: category, linkId: String(bucket.url), name });
    }
    return out;
  }

  // src/en/anikoto/settings.ts
  var DEFAULT_BASE_URL = "https://anikototv.bz";
  function settings() {
    return [{ key: "baseUrl", label: `Site address (default ${DEFAULT_BASE_URL})`, type: "text", default: "" }];
  }

  // src/en/anikoto/index.ts
  var AniKoto = class extends MediaSource {
    constructor() {
      super(...arguments);
      this.id = "anikoto";
      this.name = "AniKoto";
      this.lang = "en";
      this.defaultBaseUrl = DEFAULT_BASE_URL;
      this.version = "1.0.9";
    }
    getInfo() {
      return { ...super.getInfo(), logo: `${this.baseUrl}/favicon.ico` };
    }
    getSettings() {
      return settings();
    }
    page(url, xhr = false) {
      return this.client.text(url, { headers: pageHeaders(`${this.baseUrl}/`, xhr) });
    }
    async ajax(url) {
      return ajaxResult(await this.page(url, true));
    }
    async search(query, page) {
      const q = query.trim();
      if (!q) return [];
      return parseSearch(await this.page(searchUrl(this.baseUrl, q, page)), this.sourceId);
    }
    async getHome() {
      const rows = parseHome(await this.page(homeUrl(this.baseUrl)), this.sourceId);
      if (rows.length) return rows;
      const items = await this.recent(1);
      return items.length ? [{ title: "Recently Updated", id: "recently-updated", items }] : [];
    }
    /** Only the recent list pages; Spotlight and Top Anime are fixed. */
    async getHomePage(rowId, page) {
      return rowId === "recently-updated" && page >= 2 ? this.recent(page) : [];
    }
    async recent(page) {
      const json = await this.client.json(recentUrl(page), { headers: pageHeaders(`${this.baseUrl}/`) });
      return (json?.data ?? []).map((anime) => apiCard(anime, this.sourceId)).filter((card2) => card2 !== null);
    }
    async getDetail(url, options) {
      const slug = String(url);
      const category = options?.category === "dub" ? "dub" : "sub";
      const { detail, animeId } = parseDetail(await this.page(watchUrl(this.baseUrl, slug)), slug, this.sourceId);
      if (!animeId) return detail;
      const list = await this.ajax(episodeListUrl(this.baseUrl, animeId));
      const { episodes, sub, dub, malId } = parseEpisodes(typeof list === "string" ? list : "", category);
      return { ...detail, episodes, subCount: sub, dubCount: dub, malId };
    }
    async getVideoSources(episodeUrl2) {
      const { category, serverIds, token } = parseEpisodeUrl(episodeUrl2);
      if (!serverIds) throw new Error("AniKoto: no server ids");
      let firstError;
      try {
        const list = await this.ajax(serverListUrl(this.baseUrl, serverIds));
        const servers = parseServers(typeof list === "string" ? list : "");
        let wanted = servers.filter((server) => category === "dub" ? server.type === "dub" : server.type === "sub" || server.type === "hsub");
        if (!wanted.length) wanted = servers;
        wanted.sort((a, b) => serverRank(a.name) - serverRank(b.name));
        return await this.tryServers(wanted, category);
      } catch (error) {
        if (error.name === "ChallengeError") throw error;
        firstError = error;
      }
      if (token) {
        const extra = mapperServers(await this.client.json(`${MAPPER}${token}`, { headers: pageHeaders(`${this.baseUrl}/`) }), category);
        if (extra.length) {
          try {
            return await this.tryServers(extra, category);
          } catch {
          }
        }
      }
      throw firstError;
    }
    /** Servers in order; the first that resolves to a known embed host and yields a file wins. */
    async tryServers(servers, category) {
      for (const server of servers) {
        try {
          const result = await this.ajax(serverUrl(this.baseUrl, server.linkId));
          const embed = result && typeof result === "object" ? result.url : null;
          if (embed && PLAYER_HOST.test(embed)) return await extractPlayer(this.client, embed, this.baseUrl, category, server.name);
        } catch (error) {
          if (error.name === "ChallengeError") throw error;
        }
      }
      throw new Error("AniKoto: no playable server");
    }
  };
  var index_default = defineMediaExtension(new AniKoto());
  return __toCommonJS(index_exports);
})();
