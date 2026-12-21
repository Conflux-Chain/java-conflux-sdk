package conflux.web3j;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

public class KeystoreDirectoryTests {

    @Test
    public void testNewKeystoreDirectoryIsOwnerOnly() throws Exception {
        Path parent = Files.createTempDirectory("conflux-keystore");
        assumeTrue(parent.getFileSystem().supportedFileAttributeViews().contains("posix"));
        Files.setPosixFilePermissions(parent, PosixFilePermissions.fromString("rwxr-xr-x"));
        Path dir = parent.resolve("keys");
        try {
            new AccountManager(dir.toString(), 1);
            assertEquals("rwx------", PosixFilePermissions.toString(Files.getPosixFilePermissions(dir)));
            // an existing directory is left as it is
            new AccountManager(parent.toString(), 1);
            assertEquals("rwxr-xr-x", PosixFilePermissions.toString(Files.getPosixFilePermissions(parent)));
        } finally {
            Files.deleteIfExists(dir);
            Files.deleteIfExists(parent);
        }
    }
}
