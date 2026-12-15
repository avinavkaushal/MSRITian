async function seal(record, stage = () => {}) {
  stage("Pairing");
  const ec = {name:'ECDH',namedCurve:'P-256'};
  const subtle = crypto.subtle;
  const receiver = await subtle.importKey('spki',Uint8Array.from(atob(receiverKey), c=>c.charCodeAt(0)),ec,false,[]);
  stage("Key generation");
  const pair = await subtle.generateKey(ec,false,['deriveBits']);
  const bits = await subtle.deriveBits({name:'ECDH',public:receiver},pair.privateKey,256);
  const key = await subtle.importKey('raw',await subtle.digest('SHA-256',bits),'AES-GCM',false,['encrypt']);
  const iv = crypto.getRandomValues(new Uint8Array(12));
  stage("Encoding records");
  const encoded = new TextEncoder().encode(JSON.stringify(record));
  stage("Encryption");
  let body = encoded;
  if (encoded.length > 2048 && typeof CompressionStream === 'function') {
    stage('Packing');
    const stream = new Blob([encoded]).stream().pipeThrough(new CompressionStream('gzip'));
    body = new Uint8Array(await new Response(stream).arrayBuffer());
  }
  stage('Encryption');
  const content = await subtle.encrypt({name:'AES-GCM',iv},key,body);
  stage("Key export");
  const publicKey = await subtle.exportKey('spki',pair.publicKey);
  stage("Encoding transfer");
  return 'MSRITian1.'+[publicKey,iv,content].map(encodeTransfer).join('.')+'.end';
}

// Avoid passing thousands of arguments to String.fromCharCode on mobile.
function encodeTransfer(part) {
  const bytes = new Uint8Array(part);
  if (typeof bytes.toBase64 === 'function') return bytes.toBase64();
  let binary = '';
  for (let i=0;i<bytes.length;i++) binary += String.fromCharCode(bytes[i]);
  return btoa(binary);
}
