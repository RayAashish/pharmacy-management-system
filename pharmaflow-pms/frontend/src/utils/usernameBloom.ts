import { UsernameBloomSnapshotDto } from '../types';

const FNV1A_OFFSET_BASIS = 0xcbf29ce484222325n;
const FNV1A_PRIME = 0x100000001b3n;
const MASK_64 = 0xffffffffffffffffn;
const encoder = new TextEncoder();

function u64(val: bigint): bigint {
  return BigInt.asUintN(64, val);
}

function fnv1a64(bytes: Uint8Array): bigint {
  let hash = FNV1A_OFFSET_BASIS;
  for (let i = 0; i < bytes.length; i++) {
    hash ^= BigInt(bytes[i]);
    hash = u64(hash * FNV1A_PRIME);
  }
  return hash;
}

function splitMix64(zInput: bigint): bigint {
  let z = u64(zInput + 0x9e3779b97f4a7c15n);
  z = u64((z ^ (z >> 30n)) * 0xbf58476d1ce4e5b9n);
  z = u64((z ^ (z >> 27n)) * 0x94d049bb133111ebn);
  return u64(z ^ (z >> 31n));
}

export class ClientUsernameBloomFilter {
  private readonly bitSize: bigint;
  private readonly hashCount: number;
  private readonly bytes: Uint8Array;

  constructor(snapshot: UsernameBloomSnapshotDto) {
    this.bitSize = BigInt(snapshot.bitSize);
    this.hashCount = snapshot.hashCount;
    const raw = atob(snapshot.bitsetBase64);
    const arr = new Uint8Array(raw.length);
    for (let i = 0; i < raw.length; i++) {
      arr[i] = raw.charCodeAt(i);
    }
    this.bytes = arr;
  }

  mightContain(rawUsername: string): boolean {
    const normalized = rawUsername.trim().toLowerCase();
    if (!normalized) return false;
    const utf8 = encoder.encode(normalized);
    const h1 = fnv1a64(utf8);
    const h2 = splitMix64(h1) | 1n;

    for (let i = 0; i < this.hashCount; i++) {
      const combined = u64(h1 + BigInt(i) * h2) & MASK_64;
      const bitIndex = Number(combined % this.bitSize);
      const byteIdx = bitIndex >>> 3;
      const mask = 1 << (bitIndex & 7);
      if ((this.bytes[byteIdx] & mask) === 0) {
        return false;
      }
    }
    return true;
  }
}

export function isValidUsernameFormat(raw: string): boolean {
  const norm = raw.trim().toLowerCase();
  return norm.length >= 3 && norm.length <= 40 && /^[a-z0-9._-]+$/.test(norm);
}
