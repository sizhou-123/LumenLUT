"""Exercise the FTP receiver on Windows loopback with real, archived ARWs."""
import argparse
from ftplib import FTP, FTP_TLS
import ssl
import io
import json
from pathlib import Path
from queue import Queue
import secrets
from threading import Thread

from pyftpdlib.authorizers import DummyAuthorizer
from pyftpdlib.handlers import FTPHandler
from pyftpdlib.servers import FTPServer

from verify_ftp_inbox import verify, digest


def run(folder, originals, tls=None):
    if not originals or len({p.name.casefold() for p in originals}) != len(originals):
        raise ValueError("Supply uniquely named camera originals")
    folder.mkdir(parents=True, exist_ok=False)
    completed = Queue()

    handler = FTPHandler
    if tls:
        from pyftpdlib.handlers import TLS_FTPHandler
        handler = TLS_FTPHandler

    class Receiver(handler):
        def on_file_received(self, path):
            completed.put(Path(path).name)

    password = secrets.token_urlsafe(24)
    Receiver.authorizer = DummyAuthorizer()
    Receiver.authorizer.add_user("probe", password, str(folder), perm="elw")
    if tls:
        ca, cert, key = tls
        Receiver.certfile = str(cert)
        Receiver.keyfile = str(key)
        Receiver.tls_control_required = True
        Receiver.tls_data_required = True
    server = FTPServer(("127.0.0.1", 0), Receiver)
    port = server.socket.getsockname()[1]
    thread = Thread(target=server.serve_forever, kwargs={"timeout": 0.1}, daemon=True)
    before = [digest(p) for p in originals]
    thread.start()

    def connect():
        ftp = FTP_TLS(context=ssl.create_default_context(cafile=str(ca))) if tls else FTP()
        ftp.connect("127.0.0.1", port, timeout=30)
        ftp.login("probe", password)
        if tls:
            ftp.prot_p()
        return ftp

    try:
        first = originals[0]
        with first.open("rb") as stream, connect() as ftp:
            ftp.storbinary("STOR " + first.name, io.BytesIO(stream.read(65536)))
        assert completed.get(timeout=5) == first.name
        try:
            verify(folder, [first])
        except ValueError as error:
            if "Incomplete or different" not in str(error):
                raise
        else:
            raise RuntimeError("Partial upload escaped detection")
        with connect() as ftp:
            for path in originals:
                with path.open("rb") as stream:
                    ftp.storbinary("STOR " + path.name, stream, blocksize=262144)
                assert completed.get(timeout=5) == path.name
        rows = verify(folder, originals)
        if before != [row["sha256"] for row in rows]:
            raise RuntimeError("Original changed during transfer")
        print(json.dumps(dict(transport="WINDOWS_LOOPBACK_FTPES" if tls else "WINDOWS_LOOPBACK_FTP", hardware="UNVERIFIED_ON_HARDWARE",
                              partial_rejected=True, reconnected_full_reupload=True,
                              completed_callbacks=len(rows)+1, files=rows), indent=2))
    finally:
        server.close_all()
        thread.join(timeout=5)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("new_inbox", type=Path)
    parser.add_argument("originals", nargs="+", type=Path)
    parser.add_argument("--tls", nargs=3, type=Path, metavar=("CA", "CERT", "KEY"))
    args = parser.parse_args()
    run(args.new_inbox, args.originals, args.tls)
