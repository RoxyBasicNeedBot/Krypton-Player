/* Pure JS ISO/IEC 18004 QR Code Encoder (Byte mode, EC Level L, Versions 1..9) */
(function (root, factory) {
  if (typeof module === "object" && module.exports) {
    module.exports = factory();
  } else {
    root.KryptonQR = factory();
  }
})(typeof globalThis !== "undefined" ? globalThis : this, function () {
  "use strict";

  // Total codewords and Level-L RS block specs for Versions 1..9
  // [totalCodewords, numBlocksGroup1, dataPerBlock1, eccPerBlock, alignmentCenters]
  const SPECS = {
    1: { total: 26, data: 19, blocks: [[1, 19]], ecc: 7, align: [] },
    2: { total: 44, data: 34, blocks: [[1, 34]], ecc: 10, align: [6, 18] },
    3: { total: 70, data: 55, blocks: [[1, 55]], ecc: 15, align: [6, 22] },
    4: { total: 100, data: 80, blocks: [[1, 80]], ecc: 20, align: [6, 26] },
    5: { total: 134, data: 108, blocks: [[1, 108]], ecc: 26, align: [6, 30] },
    6: { total: 172, data: 136, blocks: [[2, 68]], ecc: 18, align: [6, 34] },
    7: { total: 196, data: 156, blocks: [[2, 78]], ecc: 20, align: [6, 22, 38] },
    8: { total: 242, data: 194, blocks: [[2, 97]], ecc: 24, align: [6, 24, 42] },
    9: { total: 292, data: 232, blocks: [[2, 116]], ecc: 30, align: [6, 26, 46] },
  };

  function gfMul(x, y) {
    let r = 0;
    for (let i = 7; i >= 0; i--) {
      if ((r & 0x80) !== 0) {
        r = ((r << 1) ^ 0x11d) & 0xff;
      } else {
        r = (r << 1) & 0xff;
      }
      if (((y >>> i) & 1) !== 0) {
        r ^= x;
      }
    }
    return r;
  }

  function rsDivisor(degree) {
    const result = new Uint8Array(degree);
    result[degree - 1] = 1;
    let root = 1;
    for (let i = 0; i < degree; i++) {
      for (let j = 0; j < degree; j++) {
        result[j] = gfMul(result[j], root);
        if (j + 1 < degree) {
          result[j] ^= result[j + 1];
        }
      }
      root = gfMul(root, 0x02);
    }
    return result;
  }

  function rsRemainder(data, degree) {
    const divisor = rsDivisor(degree);
    const result = new Uint8Array(degree);
    for (let i = 0; i < data.length; i++) {
      const factor = data[i] ^ result[0];
      result.copyWithin(0, 1);
      result[degree - 1] = 0;
      for (let j = 0; j < degree; j++) {
        result[j] ^= gfMul(divisor[j], factor);
      }
    }
    return result;
  }

  function appendBits(bitArr, val, len) {
    for (let i = len - 1; i >= 0; i--) {
      bitArr.push((val >>> i) & 1);
    }
  }

  function encodeMatrix(text) {
    const bytes = new TextEncoder().encode(String(text || ""));
    let version = 1;
    while (version <= 9) {
      const capBits = SPECS[version].data * 8;
      const needed = 4 + 8 + bytes.length * 8;
      if (needed <= capBits) break;
      version++;
    }
    if (version > 9) {
      throw new Error("Input exceeds maximum QR capacity (230 bytes)");
    }

    const spec = SPECS[version];
    const bits = [];
    appendBits(bits, 0b0100, 4); // Byte mode
    appendBits(bits, bytes.length, 8);
    for (let i = 0; i < bytes.length; i++) {
      appendBits(bits, bytes[i], 8);
    }

    const capBits = spec.data * 8;
    const termLen = Math.min(4, capBits - bits.length);
    appendBits(bits, 0, termLen);
    while (bits.length % 8 !== 0) bits.push(0);

    const padBytes = [0xec, 0x11];
    let padIdx = 0;
    while (bits.length < capBits) {
      appendBits(bits, padBytes[padIdx % 2], 8);
      padIdx++;
    }

    const dataCodewords = new Uint8Array(spec.data);
    for (let i = 0; i < spec.data; i++) {
      let b = 0;
      for (let j = 0; j < 8; j++) {
        b = (b << 1) | bits[i * 8 + j];
      }
      dataCodewords[i] = b;
    }

    // Build RS blocks & interleave
    const dataBlocks = [];
    const eccBlocks = [];
    let offset = 0;
    for (const [count, dLen] of spec.blocks) {
      for (let k = 0; k < count; k++) {
        const chunk = dataCodewords.slice(offset, offset + dLen);
        offset += dLen;
        dataBlocks.push(chunk);
        eccBlocks.push(rsRemainder(chunk, spec.ecc));
      }
    }

    const allCodewords = [];
    const maxDataLen = Math.max(...dataBlocks.map((b) => b.length));
    for (let i = 0; i < maxDataLen; i++) {
      for (const blk of dataBlocks) {
        if (i < blk.length) allCodewords.push(blk[i]);
      }
    }
    for (let i = 0; i < spec.ecc; i++) {
      for (const ecc of eccBlocks) {
        allCodewords.push(ecc[i]);
      }
    }

    const size = version * 4 + 17;
    const grid = Array.from({ length: size }, () => new Uint8Array(size));
    const isFunc = Array.from({ length: size }, () => new Uint8Array(size));

    function setFunc(x, y, dark) {
      if (x >= 0 && y >= 0 && x < size && y < size) {
        grid[y][x] = dark ? 1 : 0;
        isFunc[y][x] = 1;
      }
    }

    function drawFinder(cx, cy) {
      for (let dy = -4; dy <= 4; dy++) {
        for (let dx = -4; dx <= 4; dx++) {
          const dist = Math.max(Math.abs(dx), Math.abs(dy));
          setFunc(cx + dx, cy + dy, dist !== 2 && dist !== 4);
        }
      }
    }

    // Timing patterns
    for (let i = 0; i < size; i++) {
      setFunc(6, i, i % 2 === 0);
      setFunc(i, 6, i % 2 === 0);
    }

    drawFinder(3, 3);
    drawFinder(size - 4, 3);
    drawFinder(3, size - 4);

    // Alignment patterns
    const pos = spec.align;
    for (let i = 0; i < pos.length; i++) {
      for (let j = 0; j < pos.length; j++) {
        const isCorner =
          (i === 0 && j === 0) ||
          (i === 0 && j === pos.length - 1) ||
          (i === pos.length - 1 && j === 0);
        if (isCorner) continue;
        const cx = pos[i];
        const cy = pos[j];
        for (let dy = -2; dy <= 2; dy++) {
          for (let dx = -2; dx <= 2; dx++) {
            setFunc(cx + dx, cy + dy, Math.max(Math.abs(dx), Math.abs(dy)) !== 1);
          }
        }
      }
    }

    // Reserve format strips + dark module
    for (let i = 0; i <= 5; i++) setFunc(8, i, 0);
    setFunc(8, 7, 0);
    setFunc(8, 8, 0);
    setFunc(7, 8, 0);
    for (let i = 9; i < 15; i++) setFunc(14 - i, 8, 0);
    for (let i = 0; i < 8; i++) setFunc(size - 1 - i, 8, 0);
    for (let i = 8; i < 15; i++) setFunc(8, size - 15 + i, 0);
    setFunc(8, size - 8, 1);

    // Version info for version >= 7
    if (version >= 7) {
      let rem = version;
      for (let i = 0; i < 12; i++) rem = (rem << 1) ^ ((rem >>> 11) * 0x1f25);
      const vbits = (version << 12) | rem;
      for (let i = 0; i < 18; i++) {
        const bit = ((vbits >>> i) & 1) !== 0;
        const a = size - 11 + (i % 3);
        const b = Math.floor(i / 3);
        setFunc(a, b, bit);
        setFunc(b, a, bit);
      }
    }

    // Place data + ECC zig-zag
    const bitStream = [];
    for (const cw of allCodewords) appendBits(bitStream, cw, 8);
    let bitIdx = 0;
    for (let right = size - 1; right >= 1; right -= 2) {
      if (right === 6) right = 5;
      for (let vert = 0; vert < size; vert++) {
        for (let j = 0; j < 2; j++) {
          const x = right - j;
          const upward = ((right + 1) & 2) === 0;
          const y = upward ? size - 1 - vert : vert;
          if (!isFunc[y][x] && bitIdx < bitStream.length) {
            grid[y][x] = bitStream[bitIdx++];
          }
        }
      }
    }

    function applyMask(mask) {
      const m = grid.map((row) => new Uint8Array(row));
      for (let y = 0; y < size; y++) {
        for (let x = 0; x < size; x++) {
          if (isFunc[y][x]) continue;
          let invert = false;
          if (mask === 0) invert = (x + y) % 2 === 0;
          else if (mask === 1) invert = y % 2 === 0;
          else if (mask === 2) invert = x % 3 === 0;
          else if (mask === 3) invert = (x + y) % 3 === 0;
          else if (mask === 4) invert = (Math.floor(x / 3) + Math.floor(y / 2)) % 2 === 0;
          else if (mask === 5) invert = ((x * y) % 2) + ((x * y) % 3) === 0;
          else if (mask === 6) invert = (((x * y) % 2) + ((x * y) % 3)) % 2 === 0;
          else invert = (((x + y) % 2) + ((x * y) % 3)) % 2 === 0;
          if (invert) m[y][x] ^= 1;
        }
      }
      // Write format bits for EC Level L (01) + 3-bit mask
      const data5 = (0b01 << 3) | mask;
      let rem = data5;
      for (let i = 0; i < 10; i++) rem = (rem << 1) ^ ((rem >>> 9) * 0x537);
      const fbits = ((data5 << 10) | rem) ^ 0x5412;
      for (let i = 0; i <= 5; i++) m[i][8] = (fbits >>> i) & 1;
      m[7][8] = (fbits >>> 6) & 1;
      m[8][8] = (fbits >>> 7) & 1;
      m[8][7] = (fbits >>> 8) & 1;
      for (let i = 9; i < 15; i++) m[8][14 - i] = (fbits >>> i) & 1;
      for (let i = 0; i < 8; i++) m[8][size - 1 - i] = (fbits >>> i) & 1;
      for (let i = 8; i < 15; i++) m[size - 15 + i][8] = (fbits >>> i) & 1;
      m[size - 8][8] = 1;
      return m;
    }

    function penalty(m) {
      let score = 0;
      for (let r = 0; r < size; r++) {
        let runColor = m[r][0], runLen = 1;
        for (let c = 1; c < size; c++) {
          if (m[r][c] === runColor) {
            runLen++;
            if (runLen === 5) score += 3;
            else if (runLen > 5) score += 1;
          } else {
            runColor = m[r][c];
            runLen = 1;
          }
        }
      }
      for (let c = 0; c < size; c++) {
        let runColor = m[0][c], runLen = 1;
        for (let r = 1; r < size; r++) {
          if (m[r][c] === runColor) {
            runLen++;
            if (runLen === 5) score += 3;
            else if (runLen > 5) score += 1;
          } else {
            runColor = m[r][c];
            runLen = 1;
          }
        }
      }
      for (let r = 0; r < size - 1; r++) {
        for (let c = 0; c < size - 1; c++) {
          const v = m[r][c];
          if (m[r][c + 1] === v && m[r + 1][c] === v && m[r + 1][c + 1] === v) score += 3;
        }
      }
      return score;
    }

    let bestMask = 0;
    let bestGrid = applyMask(0);
    let bestScore = penalty(bestGrid);
    for (let m = 1; m < 8; m++) {
      const candidate = applyMask(m);
      const s = penalty(candidate);
      if (s < bestScore) {
        bestScore = s;
        bestMask = m;
        bestGrid = candidate;
      }
    }

    return { version, size, mask: bestMask, modules: bestGrid };
  }

  function renderToCanvas(canvas, text, opts) {
    const options = opts || {};
    const margin = Number.isFinite(options.margin) ? options.margin : 3;
    const darkColor = options.darkColor || "#0b0d12";
    const lightColor = options.lightColor || "#ffffff";
    const qr = encodeMatrix(text);
    const total = qr.size + margin * 2;
    const targetPx = options.size || 240;
    const scale = Math.max(2, Math.floor(targetPx / total));
    const dim = total * scale;

    canvas.width = dim;
    canvas.height = dim;
    const ctx = canvas.getContext("2d");
    ctx.fillStyle = lightColor;
    ctx.fillRect(0, 0, dim, dim);
    ctx.fillStyle = darkColor;
    for (let y = 0; y < qr.size; y++) {
      for (let x = 0; x < qr.size; x++) {
        if (qr.modules[y][x]) {
          ctx.fillRect((x + margin) * scale, (y + margin) * scale, scale, scale);
        }
      }
    }
    return qr;
  }

  return { encodeMatrix, renderToCanvas };
});
