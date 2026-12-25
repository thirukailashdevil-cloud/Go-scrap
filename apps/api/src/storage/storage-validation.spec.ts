import { BadRequestException } from '@nestjs/common';
import {
  MAX_UPLOAD_SIZE_BYTES,
  prepareStoredObject,
  sanitizeOriginalFileName,
} from './storage.interface';

describe('Storage Validation (Rich Chat Attachments)', () => {
  it('allows valid image, video, and document MIME types and sanitizes filenames', () => {
    const img = prepareStoredObject('chat-attachments', {
      originalname: '../../evil<script>.png',
      mimetype: 'image/png',
      buffer: Buffer.from('abc'),
      size: 3,
    } as any);
    expect(img.mimeType).toBe('image/png');
    expect(img.originalName).not.toContain('..');
    expect(img.originalName).not.toContain('<');

    const vid = prepareStoredObject('chat-attachments', {
      originalname: 'scrap demo.mp4',
      mimetype: 'video/mp4; codecs=avc1',
      buffer: Buffer.from('video'),
      size: 5,
    } as any);
    expect(vid.mimeType).toBe('video/mp4');

    const pdf = prepareStoredObject('chat-attachments', {
      originalname: 'receipt.pdf',
      mimetype: 'application/pdf',
      buffer: Buffer.from('%PDF'),
      size: 4,
    } as any);
    expect(pdf.mimeType).toBe('application/pdf');
    expect(sanitizeOriginalFileName('a/b/c:d.txt', 'f')).toBe('c_d.txt');
  });

  it('rejects unsupported executable MIME types and oversized uploads', () => {
    expect(() =>
      prepareStoredObject('chat-attachments', {
        originalname: 'virus.apk',
        mimetype: 'application/vnd.android.package-archive',
        buffer: Buffer.from('x'),
        size: 1,
      } as any),
    ).toThrow(BadRequestException);

    expect(() =>
      prepareStoredObject('chat-attachments', {
        originalname: 'huge.mp4',
        mimetype: 'video/mp4',
        buffer: Buffer.from('x'),
        size: MAX_UPLOAD_SIZE_BYTES + 1,
      } as any),
    ).toThrow(BadRequestException);

    expect(() =>
      prepareStoredObject('profiles', {
        originalname: 'doc.pdf',
        mimetype: 'application/pdf',
        buffer: Buffer.from('x'),
        size: 1,
      } as any),
    ).toThrow(BadRequestException);
  });
});
