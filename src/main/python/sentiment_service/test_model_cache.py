import tempfile
import unittest
from pathlib import Path

from model_cache import is_cached


class IsCachedTest(unittest.TestCase):
    def setUp(self):
        self.directory = tempfile.TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)
        self.cache = Path(self.directory.name)

    def download(self, *files):
        snapshot = self.cache / "models--org--model" / "snapshots" / "abc123"
        snapshot.mkdir(parents=True)
        for name in files:
            (snapshot / name).touch()

    def test_complete_download_is_cached(self):
        self.download("config.json", "vocab.json", "merges.txt", "pytorch_model.bin")
        self.assertTrue(is_cached("org/model", self.cache))

    def test_download_without_weights_is_not_cached(self):
        self.download("config.json", "vocab.json", "merges.txt")
        self.assertFalse(is_cached("org/model", self.cache))

    def test_model_never_downloaded_is_not_cached(self):
        self.assertFalse(is_cached("org/model", self.cache))


if __name__ == "__main__":
    unittest.main()
