"""Run the TLS variant with an ephemeral CA and a loopback-only certificate."""
import argparse
from datetime import datetime, timedelta, timezone
import ipaddress
from pathlib import Path
import tempfile

from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import rsa
from cryptography.x509.oid import ExtendedKeyUsageOID, NameOID

from phase3b_loopback import run


def certificate(name, subject_key, signing_key, parent=None):
    subject = x509.Name([x509.NameAttribute(NameOID.COMMON_NAME, name)])
    ca = parent is None
    now = datetime.now(timezone.utc)
    builder = (x509.CertificateBuilder().subject_name(subject)
               .issuer_name(subject if ca else parent.subject)
               .public_key(subject_key.public_key()).serial_number(x509.random_serial_number())
               .not_valid_before(now - timedelta(minutes=1)).not_valid_after(now + timedelta(days=1))
               .add_extension(x509.BasicConstraints(ca=ca, path_length=None), critical=True)
               .add_extension(x509.SubjectKeyIdentifier.from_public_key(subject_key.public_key()), False)
               .add_extension(x509.AuthorityKeyIdentifier.from_issuer_public_key(signing_key.public_key()), False)
               .add_extension(x509.KeyUsage(not ca, False, not ca, False, False, ca, ca, False, False), True))
    if not ca:
        builder = (builder.add_extension(x509.SubjectAlternativeName(
            [x509.IPAddress(ipaddress.ip_address("127.0.0.1"))]), False)
            .add_extension(x509.ExtendedKeyUsage([ExtendedKeyUsageOID.SERVER_AUTH]), False))
    return builder.sign(signing_key, hashes.SHA256())


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("new_inbox", type=Path)
    parser.add_argument("originals", nargs="+", type=Path)
    args = parser.parse_args()
    args.new_inbox.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=args.new_inbox.parent) as temp:
        root_key = rsa.generate_private_key(public_exponent=65537, key_size=2048)
        leaf_key = rsa.generate_private_key(public_exponent=65537, key_size=2048)
        root = certificate("Local test root", root_key, root_key)
        leaf = certificate("Local FTPES", leaf_key, root_key, root)
        ca, cert, key = (Path(temp) / name for name in ("ca.pem", "leaf.pem", "key.pem"))
        ca.write_bytes(root.public_bytes(serialization.Encoding.PEM))
        cert.write_bytes(leaf.public_bytes(serialization.Encoding.PEM))
        key.write_bytes(leaf_key.private_bytes(serialization.Encoding.PEM,
                        serialization.PrivateFormat.PKCS8, serialization.NoEncryption()))
        run(args.new_inbox, args.originals, (ca, cert, key))
