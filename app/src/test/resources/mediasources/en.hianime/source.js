// HiAnime 1, a media source for Shiori (mediaApi 1). Ported from Spyou/zangetsu-providers providers/hianime.js v1.2.2 (MIT, (c) Spyou).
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

  // src/en/hianime/index.ts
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

  // sdk/media/hls.ts
  function parseAttributes(list) {
    const out = {};
    const pattern = /([A-Z0-9-]+)=("[^"]*"|[^,]*)/g;
    let match;
    while ((match = pattern.exec(list)) !== null) {
      out[match[1]] = match[2].startsWith('"') ? match[2].slice(1, -1) : match[2];
    }
    return out;
  }
  function removeDotSegments(url) {
    const match = /^(https?:\/\/[^/?#]*)([^?#]*)(.*)$/i.exec(url);
    if (!match) return url;
    const out = [];
    const segments = match[2].split("/");
    segments.forEach((segment, index) => {
      const last = index === segments.length - 1;
      if (segment === "..") {
        if (out.length > 1) out.pop();
        if (last) out.push("");
      } else if (segment === ".") {
        if (last) out.push("");
      } else out.push(segment);
    });
    return match[1] + out.join("/") + match[3];
  }
  function resolve(uri, base) {
    if (/^https?:\/\//i.test(uri)) return uri;
    return removeDotSegments(HttpUrl.parse(base)?.resolve(uri)?.toString() ?? uri);
  }
  var numberOrNull = (value) => value === void 0 || value === "" || Number.isNaN(Number(value)) ? null : Number(value);
  function parseHlsMaster(text2, baseUrl) {
    const lines = String(text2).split(/\r?\n/).map((line) => line.trim());
    const variants = [];
    const renditions = [];
    let pending = null;
    for (const line of lines) {
      if (line.startsWith("#EXT-X-STREAM-INF:")) {
        pending = parseAttributes(line.slice("#EXT-X-STREAM-INF:".length));
      } else if (line.startsWith("#EXT-X-MEDIA:")) {
        const a = parseAttributes(line.slice("#EXT-X-MEDIA:".length));
        renditions.push({
          type: a.TYPE ?? "AUDIO",
          groupId: a["GROUP-ID"] ?? "",
          name: a.NAME ?? "",
          language: a.LANGUAGE ?? null,
          url: a.URI ? resolve(a.URI, baseUrl) : null,
          isDefault: a.DEFAULT === "YES",
          autoselect: a.AUTOSELECT === "YES"
        });
      } else if (pending && line && !line.startsWith("#")) {
        const [width, height] = (pending.RESOLUTION ?? "").split("x").map((part) => numberOrNull(part));
        variants.push({
          url: resolve(line.split("#")[0], baseUrl),
          bandwidth: numberOrNull(pending.BANDWIDTH),
          averageBandwidth: numberOrNull(pending["AVERAGE-BANDWIDTH"]),
          width: width ?? null,
          height: height ?? null,
          codecs: pending.CODECS ?? null,
          frameRate: numberOrNull(pending["FRAME-RATE"]),
          audio: pending.AUDIO ?? null,
          subtitles: pending.SUBTITLES ?? null,
          name: pending.NAME ?? null
        });
        pending = null;
      }
    }
    return { isMaster: variants.length > 0, variants, renditions };
  }
  function variantHeight(variant) {
    if (variant.height) return variant.height;
    const named = /(\d{3,4})/.exec(variant.name ?? "");
    return named ? Number(named[1]) : null;
  }
  function qualitySources(masterUrl, playlist, template, options = {}) {
    const master = parseHlsMaster(playlist, masterUrl);
    const byHeight = /* @__PURE__ */ new Map();
    for (const variant of master.variants) {
      const height = variantHeight(variant);
      if (!height || options.maxHeight && height > options.maxHeight) continue;
      const seen = byHeight.get(height);
      if (!seen || (variant.bandwidth ?? 0) > (seen.bandwidth ?? 0)) byHeight.set(height, variant);
    }
    const renditions = [...byHeight.entries()].sort((a, b) => b[0] - a[0]).map(([height, variant]) => ({ ...template, url: variant.url, quality: `${height}p` }));
    return options.includeAuto === false ? renditions : [{ ...template, url: masterUrl, quality: "auto" }, ...renditions];
  }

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
  function utf8Decode(bytes) {
    let out = "";
    for (let i = 0; i < bytes.length; ) {
      const byte = bytes[i];
      let code;
      let length;
      if (byte < 128) [code, length] = [byte, 1];
      else if (byte >= 240) [code, length] = [byte & 7, 4];
      else if (byte >= 224) [code, length] = [byte & 15, 3];
      else if (byte >= 192) [code, length] = [byte & 31, 2];
      else [code, length] = [65533, 1];
      for (let j = 1; j < length; j++) code = code << 6 | (bytes[i + j] ?? 0) & 63;
      out += String.fromCodePoint(code > 1114111 ? 65533 : code);
      i += length;
    }
    return out;
  }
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

  // src/en/hianime/api.ts
  var UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36";
  var searchUrl = (site, query) => `${site}/search?keyword=${encodeURIComponent(query)}`;
  var homeUrl = (site) => `${site}/home`;
  var detailUrl = (site, slug) => `${site}/${encodeURIComponent(slug)}`;
  var watchUrl = (site, slug) => `${site}/watch/${slug}`;
  var episodeListPath = (animeId) => `episode/list/${animeId}`;
  var serversPath = (episodeId) => `episode/servers?episodeId=${encodeURIComponent(episodeId)}`;
  var ajaxUrl = (site, path) => `${site}/api/theme/${path}`;
  var episodeUrl = (category, episodeId, number) => `hianime://${category}/${episodeId}/${number}`;
  function parseEpisodeUrl(url) {
    const parts = String(url).replace("hianime://", "").split("/");
    return { category: parts[0] === "dub" ? "dub" : "sub", episodeId: parts[1] ?? "" };
  }
  function pageHeaders(referer, xhr = false) {
    return { "User-Agent": UA, Referer: referer, ...xhr ? { "X-Requested-With": "XMLHttpRequest" } : {} };
  }

  // src/en/hianime/extractors/streams.ts
  var format = (url) => /\.srt(\?|$)/i.test(url) ? "srt" : "vtt";
  function subtitlesFrom(tracks) {
    const out = [];
    for (const track of tracks ?? []) {
      const url = track?.file ?? track?.src;
      if (!url) continue;
      if (track.kind && track.kind !== "captions" && track.kind !== "subtitles") continue;
      const lang = track.lang ?? track.label ?? "Sub";
      out.push({ url, lang, label: track.label ?? lang, format: format(url), default: Boolean(track.default) });
    }
    return out;
  }
  async function streams(client, file, headers, category, subtitles, label) {
    const template = { container: /\.m3u8(\?|$)/i.test(file) ? "hls" : "mp4", headers, kind: category, audioLang: category === "dub" ? "en" : "ja", label, subtitles };
    if (template.container !== "hls") return [{ ...template, url: file, quality: "auto" }];
    try {
      const master = await client.get(file, { headers: { "User-Agent": headers["User-Agent"], Referer: headers.Referer } });
      return qualitySources(file, master.body, template);
    } catch (error) {
      if (error.name === "ChallengeError") throw error;
      return [{ ...template, url: file, quality: "auto" }];
    }
  }

  // src/en/hianime/extractors/player.ts
  var PLAYER_HOST = /^https?:\/\/(?:[a-z0-9-]+\.)?(?:vidtube\.[a-z]+|megaplay\.[a-z]+)/i;
  function sourcesUrl(base, dataId, type) {
    const path = /megaplay\.[a-z]+/i.test(base) ? "/stream/getSourcesNew" : "/stream/getSources";
    return `${base}${path}?id=${dataId}&type=${type}`;
  }
  var cutOf = (embed) => /\/(sub|hsub|dub)\/?(?:[?#]|$)/i.exec(embed)?.[1] ?? null;
  async function extractPlayer(client, embed, site, category, label) {
    const base = /^(https?:\/\/[^/]+)/.exec(embed)?.[1] ?? "https://vidtube.site";
    const page = (await client.get(embed, { headers: { "User-Agent": UA, Referer: `${site}/` }, ensureSuccess: false })).body;
    const dataId = /data-id="(\d+)"/.exec(page)?.[1];
    if (!dataId) throw new Error("HiAnime: no embed id");
    const response = await client.get(sourcesUrl(base, dataId, cutOf(embed) ?? category), {
      headers: { "User-Agent": UA, Referer: embed, "X-Requested-With": "XMLHttpRequest" },
      ensureSuccess: false
    });
    let json;
    try {
      json = JSON.parse(response.body || "null");
    } catch {
      throw new Error("HiAnime: bad getSources");
    }
    const sources = json?.sources;
    const file = Array.isArray(sources) ? sources[0]?.file : sources?.file;
    if (!file) throw new Error("HiAnime: no stream file");
    return streams(client, file, { "User-Agent": UA, Referer: `${base}/`, Origin: base }, category, subtitlesFrom(json?.tracks), label);
  }

  // src/en/hianime/keys.ts
  var ZOKO_KEY = "otaku-embed-v1";

  // src/en/hianime/extractors/zoko.ts
  var ZOKO_HOST = /^https?:\/\/(?:[a-z0-9-]+\.)?zokoanime\.[a-z]+/i;
  function zokoConfig(html) {
    const blob = /window\.__P\s*=\s*"([^"]+)"/.exec(html)?.[1];
    if (!blob) return null;
    const bytes = prelude().base64ToBytes(blob).map((byte, index) => byte ^ ZOKO_KEY.charCodeAt(index % ZOKO_KEY.length));
    try {
      return JSON.parse(utf8Decode(Uint8Array.from(bytes)));
    } catch {
      return null;
    }
  }
  async function extractZoko(client, embed, site, category, label) {
    const base = /^(https?:\/\/[^/]+)/.exec(embed)?.[1] ?? "https://zokoanime.video";
    const html = (await client.get(embed, { headers: { "User-Agent": UA, Referer: `${site}/` }, ensureSuccess: false })).body;
    const config = zokoConfig(html);
    if (!config?.src) throw new Error("HiAnime: no Zoko stream");
    return streams(client, config.src, { "User-Agent": UA, Referer: `${base}/`, Origin: base }, category, subtitlesFrom(config.subtitles), label);
  }

  // src/en/hianime/kitsu.ts
  var HEADERS = { Accept: "application/vnd.api+json", "User-Agent": UA };
  async function kitsuStills(client, malId, episodeCount) {
    if (!malId) return {};
    const mapping = await client.json(
      `https://kitsu.io/api/edge/mappings?filter%5BexternalSite%5D=myanimelist/anime&filter%5BexternalId%5D=${encodeURIComponent(malId)}&include=item`,
      { headers: HEADERS, timeoutMs: 8e3 }
    );
    const kitsuId = mapping?.included?.find((item) => item?.type === "anime")?.id;
    if (!kitsuId) return {};
    const pages = Math.min(9, Math.max(1, Math.ceil((episodeCount || 20) / 20)));
    const stills = {};
    for (let start = 0; start < pages; start += 3) {
      const batch = [];
      for (let page = start; page < Math.min(start + 3, pages); page++) {
        batch.push(
          client.json(`https://kitsu.io/api/edge/anime/${kitsuId}/episodes?page%5Blimit%5D=20&page%5Boffset%5D=${page * 20}`, {
            headers: HEADERS,
            timeoutMs: 8e3
          })
        );
      }
      for (const result of await Promise.all(batch)) {
        for (const episode of result?.data ?? []) {
          const number = episode.attributes?.number;
          const thumbnail = episode.attributes?.thumbnail?.original;
          if (number !== null && number !== void 0 && thumbnail) stills[number] = thumbnail;
        }
      }
    }
    return stills;
  }

  // src/en/hianime/parse.ts
  function text(html) {
    return prelude().htmlText(String(html ?? "").replace(/<[^>]*>/g, "")).trim();
  }
  var year = (value) => /(19|20)\d{2}/.exec(String(value ?? ""))?.[0] ?? null;
  function slugOf(chunk) {
    return /href="[^"]*\/(?:watch\/)?([a-z0-9][a-z0-9-]*-\d+)(?:\?[^"]*)?"/i.exec(chunk)?.[1] ?? null;
  }
  var animeIdOf = (slug) => /-(\d+)$/.exec(slug)?.[1] ?? null;
  function tick(chunk, name) {
    const badge = new RegExp(`tick-${name}"[^>]*>([\\s\\S]*?)<\\/div>`).exec(chunk);
    const n = badge?.[1].replace(/<[^>]*>/g, "").match(/\d+/);
    return n ? parseInt(n[0], 10) : 0;
  }
  function parseCards(segment, sourceId) {
    const out = [];
    const seen = /* @__PURE__ */ new Set();
    const chunks = String(segment).split(/class="(?:flw-item|deslide-item|item)[\s"]|<\/section|<footer/);
    for (const chunk of chunks.slice(1)) {
      const img = /<img\b[^>]*film-poster-img[^>]*>/i.exec(chunk)?.[0];
      const slug = slugOf(chunk);
      if (!img || !slug || seen.has(slug)) continue;
      const title = /alt="([^"]+?)(?:\s+Poster)?"/i.exec(img)?.[1] ?? /title="([^"]+)"/.exec(chunk)?.[1];
      if (!title) continue;
      seen.add(slug);
      out.push({
        id: slug,
        title: text(title),
        englishTitle: text(title),
        cover: /src="([^"]+)"/i.exec(img)?.[1] ?? null,
        url: slug,
        type: "anime",
        sourceId,
        subCount: tick(chunk, "sub"),
        dubCount: tick(chunk, "dub")
      });
    }
    return out;
  }
  function parseSearch(html, sourceId) {
    const start = html.indexOf("film_list-wrap");
    if (start < 0) return [];
    const end = html.indexOf("</section", start);
    return parseCards(html.substring(start, end < 0 ? html.length : end), sourceId);
  }
  var HOME_ROWS = /* @__PURE__ */ new Set(["Trending", "Latest Episode", "New On HiAnime", "Top Upcoming"]);
  function parseHome(html, sourceId) {
    const marks = [];
    const heading = /<h2 class="cat-heading[^"]*">\s*([^<]+?)\s*<\/h2>/g;
    let match;
    while ((match = heading.exec(html)) !== null) marks.push({ name: match[1], at: match.index });
    const rows = [];
    const spotlight = parseCards(marks.length ? html.substring(0, marks[0].at) : "", sourceId);
    if (spotlight.length) rows.push({ title: "Spotlight", items: spotlight });
    marks.forEach((mark, index) => {
      if (!HOME_ROWS.has(mark.name)) return;
      const items = parseCards(html.substring(mark.at, index + 1 < marks.length ? marks[index + 1].at : html.length), sourceId);
      if (items.length) rows.push({ title: mark.name, items });
    });
    return rows;
  }
  function info(html, label) {
    const m = new RegExp(`item-head">${label}:<\\/span>\\s*<span class="name">([\\s\\S]*?)<\\/span>`).exec(html);
    return m ? text(m[1]) : null;
  }
  function infoList(html, label, cap) {
    const block = new RegExp(`item-head">${label}:<\\/span>([\\s\\S]*?)<\\/div>`).exec(html);
    if (!block) return [];
    const out = [];
    const anchor = /<a\b[^>]*>\s*([^<]+?)\s*</g;
    let m;
    while ((m = anchor.exec(block[1])) !== null && out.length < cap) {
      const value = text(m[1]);
      if (value && !out.includes(value)) out.push(value);
    }
    return out;
  }
  function parseDetail(html, slug, sourceId) {
    const stats = /class="film-stats"([\s\S]{0,1500})/.exec(html)?.[1] ?? "";
    const title = text(/<h2[^>]*class="[^"]*film-name[^"]*"[^>]*>([\s\S]*?)<\/h2>/.exec(html)?.[1]) || slug;
    const detail = {
      id: slug,
      title,
      englishTitle: title,
      url: slug,
      cover: /class="anisc-poster"[\s\S]{0,400}?<img[^>]+src="([^"]+)"/.exec(html)?.[1] ?? null,
      description: text(/class="film-description[^"]*"[\s\S]{0,200}?<div class="text">([\s\S]*?)<\/div>/.exec(html)?.[1]),
      status: info(html, "Status") ?? "unknown",
      genres: infoList(html, "Genres", 8),
      studios: infoList(html, "Studios", 4),
      type: "anime",
      sourceId,
      episodes: [],
      year: year(info(html, "Aired")),
      malId: null,
      subCount: tick(stats, "sub"),
      dubCount: tick(stats, "dub")
    };
    return { detail, animeId: /data-animeid="(\d+)"/.exec(html)?.[1] ?? animeIdOf(slug) };
  }
  function parseEpisodes(listHtml, category) {
    const episodes = [];
    let firstId = null;
    const anchor = /<a\b([^>]*\bep-item\b[^>]*)>/g;
    let m;
    while ((m = anchor.exec(listHtml)) !== null) {
      const attrs = m[1];
      const id = /data-id="(\d+)"/.exec(attrs)?.[1];
      if (!id) continue;
      firstId ?? (firstId = id);
      const number = parseInt(/data-number="(\d+)"/.exec(attrs)?.[1] ?? String(episodes.length + 1), 10);
      const title = /title="([^"]*)"/.exec(attrs)?.[1];
      episodes.push({ id: `${category}:${number}`, number, title: title ? text(title) : `Episode ${number}`, url: episodeUrl(category, id, number) });
    }
    return { episodes, firstId };
  }
  function ajaxHtml(body) {
    try {
      const json = JSON.parse(body || "null");
      return typeof json?.html === "string" ? json.html : "";
    } catch {
      return "";
    }
  }
  function decodeHash(hash) {
    try {
      return String.fromCharCode(...prelude().base64ToBytes(hash));
    } catch {
      return "";
    }
  }
  function parseServers(html) {
    const out = [];
    const row = /data-type="(\w+)"[\s\S]{0,200}?data-server-name="([^"]+)"[\s\S]{0,200}?data-hash="([^"]+)"/g;
    let m;
    while ((m = row.exec(html)) !== null) {
      const url = decodeHash(m[3]);
      if (url) out.push({ type: m[1], name: m[2], url });
    }
    return out;
  }
  function malIdFromServers(html) {
    const hash = /data-hash="([^"]+)"/g;
    let m;
    while ((m = hash.exec(html)) !== null) {
      const hit = /\/mal\/(\d+)\//.exec(decodeHash(m[1]));
      if (hit) return parseInt(hit[1], 10);
    }
    return null;
  }
  function serverRank(name) {
    const n = name.toLowerCase();
    if (n.includes("vidplay")) return 0;
    if (n.includes("zoko")) return 1;
    if (n.includes("vidstream")) return 2;
    if (n.includes("hd")) return 3;
    return 5;
  }

  // src/en/hianime/settings.ts
  var DEFAULT_BASE_URL = "https://hianime.fm";
  function settings() {
    return [{ key: "baseUrl", label: `Site address (default ${DEFAULT_BASE_URL})`, type: "text", default: "" }];
  }

  // src/en/hianime/index.ts
  var DETAIL_TTL_MS = 5 * 60 * 1e3;
  var HiAnime = class extends MediaSource {
    constructor() {
      super(...arguments);
      this.id = "hianime";
      this.name = "HiAnime";
      this.lang = "en";
      this.defaultBaseUrl = DEFAULT_BASE_URL;
      this.version = "1.2.2";
      this.detailCache = /* @__PURE__ */ new Map();
    }
    getInfo() {
      return { ...super.getInfo(), logo: `${this.baseUrl}/favicon.ico` };
    }
    getSettings() {
      return settings();
    }
    page(url, referer, xhr = false) {
      return this.client.text(url, { headers: pageHeaders(referer, xhr) });
    }
    async ajax(path, referer) {
      return ajaxHtml(await this.page(ajaxUrl(this.baseUrl, path), referer, true));
    }
    async search(query, page) {
      const q = query.trim();
      if (!q || page > 1) return [];
      return parseSearch(await this.page(searchUrl(this.baseUrl, q), `${this.baseUrl}/`), this.sourceId);
    }
    async getHome() {
      return parseHome(await this.page(homeUrl(this.baseUrl), `${this.baseUrl}/`), this.sourceId);
    }
    async getDetail(url, options) {
      const category = options?.category === "dub" ? "dub" : "sub";
      const key = `${url}|${category}`;
      const hit = this.detailCache.get(key);
      if (hit && Date.now() - hit.at < DETAIL_TTL_MS) return hit.value;
      const detail = await this.fetchDetail(String(url), category);
      if (detail.episodes.length) this.detailCache.set(key, { at: Date.now(), value: detail });
      return detail;
    }
    async fetchDetail(slug, category) {
      const watchRef = watchUrl(this.baseUrl, slug);
      const html = await this.page(detailUrl(this.baseUrl, slug), `${this.baseUrl}/`);
      const { detail, animeId } = parseDetail(html, slug, this.sourceId);
      if (!animeId) return detail;
      const { episodes, firstId } = parseEpisodes(await this.ajax(episodeListPath(animeId), watchRef), category);
      detail.episodes = episodes;
      if (!firstId) return detail;
      detail.malId = malIdFromServers(await this.ajax(serversPath(firstId), watchRef));
      const stills = await kitsuStills(this.client, detail.malId ?? null, episodes.length).catch(() => ({}));
      for (const episode of episodes) if (stills[episode.number]) episode.thumbnail = stills[episode.number];
      return detail;
    }
    async getEpisodes(url, options) {
      return (await this.getDetail(url, options)).episodes;
    }
    async getVideoSources(episodeUrl2) {
      const { category, episodeId } = parseEpisodeUrl(episodeUrl2);
      if (!/^\d+$/.test(episodeId)) throw new Error("HiAnime: no episode id");
      const servers = parseServers(await this.ajax(serversPath(episodeId), `${this.baseUrl}/watch/`));
      const wanted = servers.filter((server) => category === "dub" ? server.type === "dub" : server.type === "sub" || server.type === "hsub").sort((a, b) => serverRank(a.name) - serverRank(b.name));
      for (const server of wanted) {
        try {
          if (ZOKO_HOST.test(server.url)) return await extractZoko(this.client, server.url, this.baseUrl, category, server.name);
          if (PLAYER_HOST.test(server.url)) return await extractPlayer(this.client, server.url, this.baseUrl, category, server.name);
        } catch (error) {
          if (error.name === "ChallengeError") throw error;
        }
      }
      throw new Error("HiAnime: no playable server");
    }
  };
  var index_default = defineMediaExtension(new HiAnime());
  return __toCommonJS(index_exports);
})();
