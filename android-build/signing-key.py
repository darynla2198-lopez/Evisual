"""Crea la llave de firma de Evisual para Android a partir de una frase secreta.

La misma frase produce siempre la misma llave y el mismo certificado, así que cada
APK queda firmado igual y Android instala las versiones nuevas encima.
La frase vive solo en el secreto ANDROID_SIGNING_PHRASE de GitHub; aquí no se guarda nada.

Uso: ANDROID_SIGNING_PHRASE=... python3 signing-key.py salida.p12 contraseña-del-archivo
"""
import datetime
import hashlib
import os
import sys

from Crypto.PublicKey import RSA  # pycryptodome==3.23.0 (fijado: la llave depende del algoritmo)
from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.serialization import pkcs12
from cryptography.x509.oid import NameOID

phrase = os.environ.get('ANDROID_SIGNING_PHRASE', '')
if len(phrase) < 12:
    sys.exit('Falta ANDROID_SIGNING_PHRASE (mínimo 12 caracteres).')
out, pw = sys.argv[1], sys.argv[2].encode()

seed = hashlib.scrypt(phrase.encode('utf-8'), salt=b'evisual-android-firma-v1', n=2 ** 15, r=8, p=1, maxmem=2 ** 27, dklen=64)


class Stream:
    """Fuente de bytes determinista (SHAKE-256 de la semilla) para generar los primos."""
    def __init__(self, s):
        self.s, self.pos = s, 0

    def __call__(self, n):
        out = hashlib.shake_256(self.s + self.pos.to_bytes(8, 'big')).digest(n)
        self.pos += 1
        return out


rsa = RSA.generate(2048, randfunc=Stream(seed))
key = serialization.load_pem_private_key(rsa.export_key(format='PEM', pkcs=8), password=None)
name = x509.Name([x509.NameAttribute(NameOID.COMMON_NAME, 'Evisual'), x509.NameAttribute(NameOID.ORGANIZATION_NAME, 'Evisual'), x509.NameAttribute(NameOID.COUNTRY_NAME, 'PE')])
cert = (x509.CertificateBuilder().subject_name(name).issuer_name(name).public_key(key.public_key())
        .serial_number(int.from_bytes(hashlib.sha256(seed).digest()[:16], 'big') >> 1)
        .not_valid_before(datetime.datetime(2026, 1, 1, tzinfo=datetime.timezone.utc))
        .not_valid_after(datetime.datetime(2076, 1, 1, tzinfo=datetime.timezone.utc))
        .sign(key, hashes.SHA256()))
with open(out, 'wb') as f:
    f.write(pkcs12.serialize_key_and_certificates(b'evisual', key, cert, None, serialization.BestAvailableEncryption(pw)))
print('Certificado SHA-256:', cert.fingerprint(hashes.SHA256()).hex())
