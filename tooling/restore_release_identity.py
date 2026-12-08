"""Restore the named files from the private backup into the runner's private temp folder."""
import base64
import io
import os
from pathlib import Path, PurePosixPath
import zipfile

from build_apk import release_identity

if __name__ == "__main__":
    folder = Path(os.environ["CROSSWORD_SIGNING_DIR"])
    folder.mkdir(mode=0o700,parents=True,exist_ok=False)
    encoded = os.environ.pop("CROSSSTUDIO_SIGNING_ZIP_B64", "")
    if not encoded:
        raise SystemExit("The CrossStudio release backup secret is missing.")
    backup = base64.b64decode("".join(encoded.split()),validate=True)
    names = ["crossword-studio.p12", "password.txt"]
    with zipfile.ZipFile(io.BytesIO(backup)) as archive:
        for name in names:
            members = [i for i in archive.infolist() if not i.is_dir() and PurePosixPath(i.filename).name == name]
            if len(members)!=1 or not 0 < members[0].file_size <= 36000:
                raise SystemExit("The backup must contain one original " + name)
            fd = os.open(folder / name,os.O_CREAT|os.O_EXCL|os.O_WRONLY,0o600)
            with os.fdopen(fd,"wb") as out:
                out.write(archive.read(members[0]))
    release_identity()
    print("Original public signing certificate verified.")
