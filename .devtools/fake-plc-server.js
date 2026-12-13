const net = require('net');

const coils = new Array(64).fill(false);
const discreteInputs = Array.from({ length: 64 }, (_, i) => i % 3 === 0);
const inputRegisters = Array.from(
  { length: 256 },
  (_, i) => [1234, 5000, 27648, 0, 65535, 42, 100, 250, 999, 7, 11, 13, 17, 19, 23, 29][i] ?? i * 10,
);
const holdingRegisters = Array.from({ length: 64 }, (_, i) => i * 100);

function handle(fc, pdu) {
  const address = pdu.readUInt16BE(1);

  if (fc === 1 || fc === 2) {
    const quantity = pdu.readUInt16BE(3);
    const source = fc === 1 ? coils : discreteInputs;
    if (address + quantity > source.length) throw { code: 2 };
    const bytes = Buffer.alloc(Math.ceil(quantity / 8));
    for (let i = 0; i < quantity; i += 1) {
      if (source[address + i]) bytes[i >> 3] |= 1 << (i & 7);
    }
    return Buffer.concat([Buffer.from([fc, bytes.length]), bytes]);
  }

  if (fc === 3 || fc === 4) {
    const quantity = pdu.readUInt16BE(3);
    const source = fc === 3 ? holdingRegisters : inputRegisters;
    if (address + quantity > source.length) throw { code: 2 };
    const data = Buffer.alloc(quantity * 2);
    for (let i = 0; i < quantity; i += 1) {
      data.writeUInt16BE(source[address + i] & 0xFFFF, i * 2);
    }
    return Buffer.concat([Buffer.from([fc, quantity * 2]), data]);
  }

  if (fc === 5) {
    const value = pdu.readUInt16BE(3);
    if (address >= coils.length) throw { code: 2 };
    coils[address] = value === 0xFF00;
    console.log(`FC5 coil[${address}] = ${coils[address]}`);
    return Buffer.from(pdu.subarray(0, 5));
  }

  if (fc === 6) {
    const value = pdu.readUInt16BE(3);
    if (address >= holdingRegisters.length) throw { code: 2 };
    holdingRegisters[address] = value;
    console.log(`FC6 holding[${address}] = ${value}`);
    return Buffer.from(pdu.subarray(0, 5));
  }

  if (fc === 23) {
    const readAddress = pdu.readUInt16BE(1);
    const readQuantity = pdu.readUInt16BE(3);
    const writeAddress = pdu.readUInt16BE(5);
    const writeQuantity = pdu.readUInt16BE(7);
    if (readAddress + readQuantity > holdingRegisters.length) throw { code: 2 };
    if (writeAddress + writeQuantity > holdingRegisters.length) throw { code: 2 };
    for (let i = 0; i < writeQuantity; i += 1) {
      holdingRegisters[writeAddress + i] = pdu.readUInt16BE(10 + i * 2);
    }
    console.log(
      `FC23 write holding[${writeAddress}..${writeAddress + writeQuantity - 1}] read holding[${readAddress}..${readAddress + readQuantity - 1}]`,
    );
    const data = Buffer.alloc(readQuantity * 2);
    for (let i = 0; i < readQuantity; i += 1) {
      data.writeUInt16BE(holdingRegisters[readAddress + i] & 0xFFFF, i * 2);
    }
    return Buffer.concat([Buffer.from([23, data.length]), data]);
  }

  if (fc === 16) {
    const quantity = pdu.readUInt16BE(3);
    if (address + quantity > holdingRegisters.length) throw { code: 2 };
    for (let i = 0; i < quantity; i += 1) {
      holdingRegisters[address + i] = pdu.readUInt16BE(6 + i * 2);
    }
    console.log(`FC16 holding[${address}..${address + quantity - 1}]`);
    return Buffer.from([16, pdu[1], pdu[2], pdu[3], pdu[4]]);
  }

  throw { code: 1 };
}

net.createServer((socket) => {
  console.log('client connected');
  let buffer = Buffer.alloc(0);
  socket.on('data', (chunk) => {
    buffer = Buffer.concat([buffer, chunk]);
    while (buffer.length >= 7) {
      const length = buffer.readUInt16BE(4);
      const total = 6 + length;
      if (buffer.length < total) break;
      const frame = buffer.subarray(0, total);
      buffer = buffer.subarray(total);
      const transactionId = frame.readUInt16BE(0);
      const unitId = frame[6];
      const pdu = frame.subarray(7);
      const functionCode = pdu[0];
      const header = Buffer.alloc(7);
      header.writeUInt16BE(transactionId, 0);
      header.writeUInt16BE(0, 2);
      header[6] = unitId;
      try {
        const response = handle(functionCode, pdu);
        header.writeUInt16BE(response.length + 1, 4);
        socket.write(Buffer.concat([header, response]));
      } catch (error) {
        const response = Buffer.from([functionCode | 0x80, error.code || 4]);
        header.writeUInt16BE(3, 4);
        socket.write(Buffer.concat([header, response]));
      }
    }
  });
  socket.on('error', () => {});
  socket.on('close', () => console.log('client disconnected'));
}).listen(5020, '0.0.0.0', () => {
  console.log('fake Modbus server listening on port 5020');
});
