package fun.falvideo;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

public class KeychainStore {

    private static final String ACCOUNT = "fal-api-key";
    private static final String STORABLE_KEY = "[A-Za-z0-9:_.\\-]+";

    private final String service;

    public KeychainStore(String service) {
        this.service = service;
    }

    public Optional<String> load() {
        Result result = security(null, "find-generic-password", "-a", ACCOUNT, "-s", service, "-w");
        String key = result.output().trim();
        return result.exitCode() == 0 && !key.isEmpty() ? Optional.of(key) : Optional.empty();
    }

    public void save(String key) {
        if (!key.matches(STORABLE_KEY)) {
            throw new FalException("That key has characters a fal key should not have, so it was not saved.");
        }
        String command = "add-generic-password -U -a " + ACCOUNT + " -s " + service + " -w " + key + "\n";
        security(command, "-i");
        if (!load().map(key::equals).orElse(false)) {
            throw new FalException("The key could not be saved to your Keychain.");
        }
    }

    public void forget() {
        security(null, "delete-generic-password", "-a", ACCOUNT, "-s", service);
    }

    private record Result(int exitCode, String output) {}

    private static Result security(String stdin, String... arguments) {
        String[] command = new String[arguments.length + 1];
        command[0] = "/usr/bin/security";
        System.arraycopy(arguments, 0, command, 1, arguments.length);
        try {
            Process process = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            try (OutputStream toProcess = process.getOutputStream()) {
                if (stdin != null) {
                    toProcess.write(stdin.getBytes(StandardCharsets.UTF_8));
                }
            }
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            if (!process.waitFor(30, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new FalException("Your Keychain did not answer.");
            }
            return new Result(process.exitValue(), output);
        } catch (IOException e) {
            throw new FalException("Could not use your Keychain: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new FalException("Interrupted while using your Keychain");
        }
    }
}
