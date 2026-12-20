"""Create a disposable, unsigned-by-production Android checkout for loopback acceptance."""

import argparse
from pathlib import Path
import shutil
import subprocess
import zipfile
from tempfile import TemporaryFile


ROOT = Path(__file__).resolve().parents[2]
PACKAGE = "com.nekolaska.calabiyau"
LOOPBACK = "http://127.0.0.1:18796"
MODULES = (
    "settings.gradle.kts", "build.gradle.kts", "gradle.properties", "gradle",
    "gradlew", "gradlew.bat", "buildSrc", "androidApp", "desktopApp", "shared",
    "downloadPage/public/data/weapons", "downloadPage/src/i18n/data",
)


def copy_working_tree(dest):
    paths = subprocess.check_output(
        ["git", "ls-files", "-z", "--cached", "--others", "--exclude-standard", "--", *MODULES], cwd=ROOT
    ).decode().split("\0")
    for name in filter(None, paths):
        source = ROOT / name
        if not source.is_file() or source.is_symlink() or source.name == "local.properties":
            continue
        target = dest / name
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(source, target)


def prepare(dest, legacy, full):
    if dest == ROOT or ROOT in dest.parents or dest in ROOT.parents:
        raise SystemExit("Use a separate directory outside the repository")
    marker = dest / ".community-loopback"
    identity = f"{ROOT}\n22e5d05" if legacy else str(ROOT)
    if full:
        identity += "\nfull"
    if dest.exists() and not (marker.is_file() and marker.read_text(encoding="utf8") == identity):
        raise SystemExit("Provide a new, dedicated directory")
    dest.mkdir(parents=True, exist_ok=True)
    marker.write_text(identity, encoding="utf8")
    if legacy:
        with TemporaryFile(dir=dest) as archive:
            subprocess.run(["git", "archive", "--format=zip", "22e5d05", "--", *MODULES],
                           cwd=ROOT, stdout=archive, check=True)
            with zipfile.ZipFile(archive) as files:
                files.extractall(dest)
    else:
        copy_working_tree(dest)

    def replace(name, before, after):
        file = dest / name
        raw = file.read_bytes()
        if raw.count(before.encode()) != 1:
            raise SystemExit(f"Review the fixture adapter for {name}")
        file.write_bytes(raw.replace(before.encode(), after.encode()))

    replace("androidApp/build.gradle.kts", f'applicationId = "{PACKAGE}"',
            f'applicationId = "{PACKAGE}.acceptance"')
    replace("shared/src/commonMain/kotlin/data/CustomUserApi.kt",
            'DEFAULT_BASE_URL = "https://wiki.nekolaska.vip"', f'DEFAULT_BASE_URL = "{LOOPBACK}"')
    app = Path("androidApp/src/main/kotlin/com/nekolaska/calabiyau")
    replace(app / "core/wiki/WikiAuthHelper.kt", 'WIKI_ROOT_URL = "https://wiki.biligame.com"',
            f'WIKI_ROOT_URL = "{LOOPBACK}"')
    def install_adapter(name):
        target = dest / app / name
        if legacy:
            # The 2.6.0 client predates both feature.community and refreshCookies().
            target.write_bytes(subprocess.check_output(
                ["git", "show", f"3c79121:scripts/community/{name}"], cwd=ROOT))
        else:
            shutil.copyfile(Path(__file__).with_name(name), target)

    install_adapter("FixtureAccount.kt")
    if full:
        replace(app / "core/wiki/WikiUserApi.kt", '"https://wiki.biligame.com/klbq/api.php"',
                f'"{LOOPBACK}/klbq/api.php"')
        replace(app / "MainActivity.kt", "AppPrefs.init(this)", """AppPrefs.init(this)
        selectFixtureAccount(intent)
        AppPrefs.usageStatsEnabled = false
        AppPrefs.lastUpdateCheck = System.currentTimeMillis()""")
        replace(app / "MainActivity.kt", "super.onNewIntent(intent)",
                "super.onNewIntent(intent)\n        selectFixtureAccount(intent)")
    else:
        install_adapter("MainActivity.kt")
    print("Prepared isolated community client in", dest)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("destination", type=Path)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--legacy", action="store_true", help="use the released 2.6.0 board sources")
    mode.add_argument("--full", action="store_true", help="keep the application home screen and drawer")
    args = parser.parse_args()
    prepare(args.destination.resolve(), args.legacy, args.full)
