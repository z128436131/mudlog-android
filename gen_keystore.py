import datetime
from cryptography import x509
from cryptography.x509.oid import NameOID
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import rsa
from cryptography.hazmat.primitives.serialization import pkcs12

key = rsa.generate_private_key(public_exponent=65537, key_size=2048)
name = x509.Name([
    x509.NameAttribute(NameOID.COMMON_NAME, u"MudLog"),
    x509.NameAttribute(NameOID.ORGANIZATION_NAME, u"MudLog"),
    x509.NameAttribute(NameOID.COUNTRY_NAME, u"CN"),
])
now = datetime.datetime.now(datetime.timezone.utc)
cert = (
    x509.CertificateBuilder()
    .subject_name(name)
    .issuer_name(name)
    .public_key(key.public_key())
    .serial_number(x509.random_serial_number())
    .not_valid_before(now - datetime.timedelta(days=1))
    .not_valid_after(now + datetime.timedelta(days=365 * 25))
    .add_extension(x509.BasicConstraints(ca=True, path_length=None), critical=True)
    .sign(key, hashes.SHA256())
)
password = b"mudlog2024"
p12 = pkcs12.serialize_key_and_certificates(
    name=b"mudlog",
    key=key,
    cert=cert,
    cas=None,
    encryption_algorithm=serialization.BestAvailableEncryption(password),
)
out = r"D:\gongzuo\ai\MudLog\app\mudlog-release.p12"
with open(out, "wb") as f:
    f.write(p12)
print("wrote", out, len(p12), "bytes")
