import { BadRequestException, Injectable } from '@nestjs/common';
import * as dns from 'dns/promises';
import * as net from 'net';

export interface LinkPreviewResult {
  url: string;
  domain: string;
  title: string;
  description: string;
  imageUrl: string | null;
  siteName: string;
}

interface CacheEntry {
  expiresAt: number;
  data: LinkPreviewResult;
}

const MAX_REDIRECTS = 3;
const MAX_BODY_BYTES = 256 * 1024;
const FETCH_TIMEOUT_MS = 4000;
const CACHE_TTL_MS = 15 * 60 * 1000;
const CACHE_MAX_ENTRIES = 200;

export function isPrivateOrReservedIp(rawIp: string): boolean {
  const ip = rawIp.trim().toLowerCase();
  if (!ip) return true;

  // Handle IPv4-mapped IPv6 addresses like ::ffff:127.0.0.1
  if (ip.startsWith('::ffff:')) {
    const mapped = ip.slice(7);
    if (net.isIPv4(mapped)) {
      return isPrivateOrReservedIp(mapped);
    }
  }

  if (net.isIPv4(ip)) {
    const parts = ip.split('.').map(Number);
    if (parts.length !== 4 || parts.some((n) => Number.isNaN(n) || n < 0 || n > 255)) {
      return true;
    }
    const [a, b] = parts;
    if (a === 0) return true; // 0.0.0.0/8
    if (a === 10) return true; // 10.0.0.0/8
    if (a === 100 && b >= 64 && b <= 127) return true; // CGNAT 100.64.0.0/10
    if (a === 127) return true; // Loopback 127.0.0.0/8
    if (a === 169 && b === 254) return true; // Link-local / cloud metadata 169.254.0.0/16
    if (a === 172 && b >= 16 && b <= 31) return true; // 172.16.0.0/12
    if (a === 192 && b === 168) return true; // 192.168.0.0/16
    if (a === 192 && b === 0 && parts[2] === 0) return true; // 192.0.0.0/24
    if (a >= 224) return true; // Multicast & reserved 224.0.0.0/4+
    return false;
  }

  if (net.isIPv6(ip)) {
    if (ip === '::' || ip === '::1') return true;
    if (ip.startsWith('fc') || ip.startsWith('fd')) return true; // Unique local fc00::/7
    if (ip.startsWith('fe8') || ip.startsWith('fe9') || ip.startsWith('fea') || ip.startsWith('feb')) {
      return true; // Link-local fe80::/10
    }
    if (ip.startsWith('ff')) return true; // Multicast ff00::/8
    return false;
  }

  return true;
}

function decodeHtmlEntities(input: string): string {
  return input
    .replace(/&amp;/gi, '&')
    .replace(/&lt;/gi, '<')
    .replace(/&gt;/gi, '>')
    .replace(/&quot;/gi, '"')
    .replace(/&#39;/gi, "'")
    .replace(/&#x27;/gi, "'")
    .replace(/&nbsp;/gi, ' ')
    .replace(/\s+/g, ' ')
    .trim();
}

function extractMetaContent(html: string, keys: string[]): string {
  for (const key of keys) {
    const escaped = key.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
    const propFirst = new RegExp(
      `<meta[^>]+(?:property|name)=["']${escaped}["'][^>]+content=["']([^"']{1,600})["'][^>]*>`,
      'i',
    );
    const contentFirst = new RegExp(
      `<meta[^>]+content=["']([^"']{1,600})["'][^>]+(?:property|name)=["']${escaped}["'][^>]*>`,
      'i',
    );
    const match = html.match(propFirst) || html.match(contentFirst);
    if (match?.[1]) {
      return decodeHtmlEntities(match[1]);
    }
  }
  return '';
}

function extractTitleTag(html: string): string {
  const match = html.match(/<title[^>]*>([^<]{1,300})<\/title>/i);
  return match?.[1] ? decodeHtmlEntities(match[1]) : '';
}

@Injectable()
export class LinkPreviewService {
  private readonly cache = new Map<string, CacheEntry>();

  async validateSafePublicUrl(rawUrl: string): Promise<URL> {
    let parsed: URL;
    try {
      parsed = new URL((rawUrl || '').trim());
    } catch {
      throw new BadRequestException('Invalid URL');
    }

    if (parsed.protocol !== 'http:' && parsed.protocol !== 'https:') {
      throw new BadRequestException('Only http and https URLs are allowed');
    }
    if (parsed.username || parsed.password) {
      throw new BadRequestException('URLs with embedded credentials are not allowed');
    }
    if (parsed.port && parsed.port !== '80' && parsed.port !== '443') {
      throw new BadRequestException('Non-standard URL ports are not allowed');
    }

    const hostname = parsed.hostname.toLowerCase();
    if (!hostname || hostname === 'localhost' || hostname.endsWith('.local') || hostname.endsWith('.internal')) {
      throw new BadRequestException('Local or internal hosts are blocked');
    }

    if (net.isIP(hostname)) {
      if (isPrivateOrReservedIp(hostname)) {
        throw new BadRequestException('Private or reserved IP addresses are blocked');
      }
      return parsed;
    }

    let addresses: Array<{ address: string }>;
    try {
      addresses = await dns.lookup(hostname, { all: true });
    } catch {
      throw new BadRequestException('Could not resolve URL hostname');
    }
    if (!addresses.length) {
      throw new BadRequestException('Hostname resolved to no addresses');
    }
    for (const addr of addresses) {
      if (isPrivateOrReservedIp(addr.address)) {
        throw new BadRequestException('Resolved host points to a private or reserved IP address');
      }
    }

    return parsed;
  }

  private async readLimitedHtml(response: Response): Promise<string> {
    if (!response.body) return '';
    const reader = response.body.getReader();
    const decoder = new TextDecoder('utf-8');
    let total = 0;
    let html = '';
    while (total < MAX_BODY_BYTES) {
      const { done, value } = await reader.read();
      if (done) break;
      if (value) {
        total += value.byteLength;
        html += decoder.decode(value, { stream: true });
      }
    }
    await reader.cancel().catch(() => undefined);
    return html;
  }

  async fetchPreview(rawUrl: string): Promise<LinkPreviewResult> {
    const initialUrl = await this.validateSafePublicUrl(rawUrl);
    const cacheKey = initialUrl.toString();
    const now = Date.now();
    const cached = this.cache.get(cacheKey);
    if (cached && cached.expiresAt > now) {
      return cached.data;
    }

    const fallback: LinkPreviewResult = {
      url: cacheKey,
      domain: initialUrl.hostname.replace(/^www\./, ''),
      title: initialUrl.hostname.replace(/^www\./, ''),
      description: '',
      imageUrl: null,
      siteName: initialUrl.hostname.replace(/^www\./, ''),
    };

    try {
      let currentUrl = initialUrl;
      let response: Response | null = null;

      for (let hop = 0; hop <= MAX_REDIRECTS; hop++) {
        const controller = new AbortController();
        const timer = setTimeout(() => controller.abort(), FETCH_TIMEOUT_MS);
        try {
          response = await fetch(currentUrl.toString(), {
            method: 'GET',
            redirect: 'manual',
            signal: controller.signal,
            headers: {
              Accept: 'text/html,application/xhtml+xml;q=0.9',
              'User-Agent': 'GoScrapLinkPreview/1.0 (+https://go-scrap.onrender.com)',
            },
          });
        } finally {
          clearTimeout(timer);
        }

        if (response.status >= 300 && response.status < 400) {
          const location = response.headers.get('location');
          if (!location || hop === MAX_REDIRECTS) {
            return fallback;
          }
          const nextUrl = new URL(location, currentUrl).toString();
          currentUrl = await this.validateSafePublicUrl(nextUrl);
          continue;
        }
        break;
      }

      if (!response || !response.ok) {
        return fallback;
      }

      const contentType = (response.headers.get('content-type') || '').toLowerCase();
      if (!contentType.includes('text/html') && !contentType.includes('application/xhtml+xml')) {
        return fallback;
      }

      const html = await this.readLimitedHtml(response);
      const title =
        extractMetaContent(html, ['og:title', 'twitter:title']) ||
        extractTitleTag(html) ||
        fallback.title;
      const description = extractMetaContent(html, [
        'og:description',
        'twitter:description',
        'description',
      ]);
      const siteName =
        extractMetaContent(html, ['og:site_name']) ||
        currentUrl.hostname.replace(/^www\./, '');
      const rawImage = extractMetaContent(html, ['og:image', 'twitter:image']);

      let safeImageUrl: string | null = null;
      if (rawImage) {
        try {
          const resolvedImg = new URL(rawImage, currentUrl).toString();
          const checked = await this.validateSafePublicUrl(resolvedImg);
          safeImageUrl = checked.toString();
        } catch {
          safeImageUrl = null;
        }
      }

      const result: LinkPreviewResult = {
        url: cacheKey,
        domain: currentUrl.hostname.replace(/^www\./, ''),
        title: title.slice(0, 140),
        description: description.slice(0, 260),
        imageUrl: safeImageUrl,
        siteName: siteName.slice(0, 80),
      };

      if (this.cache.size >= CACHE_MAX_ENTRIES) {
        const oldestKey = this.cache.keys().next().value;
        if (oldestKey) this.cache.delete(oldestKey);
      }
      this.cache.set(cacheKey, { expiresAt: now + CACHE_TTL_MS, data: result });
      return result;
    } catch {
      return fallback;
    }
  }
}
