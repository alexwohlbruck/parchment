"""Reject an incomplete or dynamic SDK before signing any app in a release."""
import plistlib
import sys
from pathlib import Path


def check(root: Path, target: str) -> None:
    required = {
        'ios': {''},
        'mac': {'maccatalyst'},
        'apple': {'', 'maccatalyst'},
        'all': {'', 'maccatalyst'},
    }[target]
    manifest = plistlib.loads((root / 'Info.plist').read_bytes())
    for entry in manifest['AvailableLibraries']:
        variant = entry.get('SupportedPlatformVariant', '')
        if (entry['SupportedPlatform'] != 'ios' or variant not in required
                or 'arm64' not in entry['SupportedArchitectures']):
            continue
        framework = root / entry['LibraryIdentifier'] / entry['LibraryPath']
        if framework.name != 'Ressel.framework' or not framework.resolve().is_relative_to(root.resolve()):
            raise ValueError('Expected Ressel.framework inside the SDK')
        with (framework / 'Ressel').open('rb') as library:
            if library.read(8) != b'!<arch>\n':
                raise ValueError('Ressel must be a static framework')
        triple = 'arm64-apple-ios' + ('-macabi' if variant else '')
        interface = framework / 'Modules' / 'Ressel.swiftmodule' / (triple + '.swiftinterface')
        if not interface.is_file():
            raise ValueError('Missing Swift interface for ' + triple)
        required.remove(variant)
    if required:
        raise ValueError('Missing arm64 slice for ' + ', '.join(v or 'iOS device' for v in sorted(required)))


if __name__ == '__main__':
    check(Path(sys.argv[1]), sys.argv[2])
