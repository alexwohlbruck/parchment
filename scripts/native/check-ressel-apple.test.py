from importlib.util import module_from_spec, spec_from_file_location
from pathlib import Path
import plistlib
import tempfile
import unittest

spec = spec_from_file_location('check', Path(__file__).with_name('check-ressel-apple.py'))
checker = module_from_spec(spec)
spec.loader.exec_module(checker)


class EngineSlices(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.root = Path(folder.name)
        self.entries = []

    def add(self, variant='', arch='arm64', contents=b'!<arch>\n'):
        identifier = f'ios-{arch}-{variant}'
        framework = self.root / identifier / 'Ressel.framework'
        framework.mkdir(parents=True)
        (framework / 'Ressel').write_bytes(contents)
        module = framework / 'Modules' / 'Ressel.swiftmodule'
        module.mkdir(parents=True)
        triple = arch + '-apple-ios' + ('-macabi' if variant == 'maccatalyst' else '')
        (module / (triple + '.swiftinterface')).write_text('// swift-interface-format-version: 1.0')
        self.entries.append(dict(LibraryIdentifier=identifier, LibraryPath='Ressel.framework',
                                 SupportedPlatform='ios', SupportedArchitectures=[arch],
                                 **({'SupportedPlatformVariant': variant} if variant else {})))
        (self.root / 'Info.plist').write_bytes(plistlib.dumps(dict(AvailableLibraries=self.entries)))

    def test_device_only(self):
        self.add()
        checker.check(self.root, 'ios')
        for target in ('mac', 'apple', 'all'):
            with self.assertRaisesRegex(ValueError, 'maccatalyst'):
                checker.check(self.root, target)

    def test_simulator_and_wrong_arch_do_not_count(self):
        self.add('simulator')
        self.add(arch='x86_64')
        with self.assertRaisesRegex(ValueError, 'iOS device'):
            checker.check(self.root, 'ios')

    def test_all(self):
        self.add()
        self.add('maccatalyst')
        for target in ('mac', 'apple', 'all', 'ios'):
            checker.check(self.root, target)

    def test_missing_module(self):
        self.add()
        next(self.root.rglob('*.swiftinterface')).unlink()
        with self.assertRaisesRegex(ValueError, 'Swift interface'):
            checker.check(self.root, 'ios')

    def test_dynamic_framework_rejected(self):
        self.add(contents=b'wrong')
        with self.assertRaisesRegex(ValueError, 'static'):
            checker.check(self.root, 'ios')


if __name__ == '__main__':
    unittest.main()
