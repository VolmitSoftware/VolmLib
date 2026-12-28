package art.arcane.volmlib.util.editor.service;

import art.arcane.volmlib.util.editor.service.OfflinePermission.Answer;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Asks LuckPerms about a player who is not online. By reflection, since Paper hides the classes of one plugin from another.
 * It may load the player from storage, so never ask on the server thread.
 */
public final class LuckPermsLookup {
    /** The class LuckPerms registers its service under. */
    public static final String SERVICE = "net.luckperms.api.LuckPerms";
    private static final long LOAD_SECONDS = 10;

    private LuckPermsLookup() {}

    /** The answer for {@code node}, or empty when LuckPerms cannot load the player in time. */
    public static Optional<Answer> ask(Class<?> service, Object luckPerms, UUID player, String node) {
        try {
            Class<?> users = service.getMethod("getUserManager").getReturnType();
            Object manager = service.getMethod("getUserManager").invoke(luckPerms);
            CompletableFuture<?> loading = (CompletableFuture<?>) users.getMethod("loadUser", UUID.class).invoke(manager, player);
            Object user = loading.get(LOAD_SECONDS, TimeUnit.SECONDS);
            if (user == null) return Optional.empty();
            Class<?> holder = users.getMethod("getUser", UUID.class).getReturnType();
            Class<?> cache = holder.getMethod("getCachedData").getReturnType();
            Class<?> permissions = cache.getMethod("getPermissionData").getReturnType();
            Object data = cache.getMethod("getPermissionData").invoke(holder.getMethod("getCachedData").invoke(user));
            Object answer = permissions.getMethod("checkPermission", String.class).invoke(data, node);
            return Optional.of(switch (String.valueOf(answer)) {
                case "TRUE" -> Answer.GRANTED;
                case "FALSE" -> Answer.DENIED;
                default -> Answer.UNSET;
            });
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } catch (ReflectiveOperationException | ExecutionException | TimeoutException | RuntimeException | LinkageError unavailable) {
            return Optional.empty();
        }
    }
}
