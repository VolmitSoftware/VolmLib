package art.arcane.volmlib.util.editor.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import art.arcane.volmlib.util.editor.service.OfflinePermission.Answer;
import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiFunction;
import net.luckperms.api.LuckPerms;
import net.luckperms.api.cacheddata.CachedDataManager;
import net.luckperms.api.cacheddata.CachedPermissionData;
import net.luckperms.api.model.user.User;
import net.luckperms.api.model.user.UserManager;
import net.luckperms.api.util.Tristate;
import org.junit.jupiter.api.Test;

/** The names {@link LuckPermsLookup} calls, against the real API. */
class LuckPermsLookupTest {
    private static final UUID COOPER = UUID.fromString("0f6c1f0e-0000-4000-8000-000000000001");

    @SuppressWarnings("unchecked")
    private static <T> T stub(Class<T> type, BiFunction<String, Object[], Object> answers) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (Object self, java.lang.reflect.Method method, Object[] arguments) -> answers.apply(method.getName(), arguments));
    }

    private static LuckPerms luckPerms(CompletableFuture<User> loaded) {
        UserManager users = stub(UserManager.class, (String method, Object[] arguments) -> method.equals("loadUser") && arguments[0].equals(COOPER) ? loaded : null);
        return stub(LuckPerms.class, (String method, Object[] arguments) -> method.equals("getUserManager") ? users : null);
    }

    private static User user(Map<String, Tristate> set) {
        CachedPermissionData permissions = stub(CachedPermissionData.class, (String method, Object[] arguments) -> method.equals("checkPermission") ? set.getOrDefault((String) arguments[0], Tristate.UNDEFINED) : null);
        CachedDataManager data = stub(CachedDataManager.class, (String method, Object[] arguments) -> method.equals("getPermissionData") ? permissions : null);
        return stub(User.class, (String method, Object[] arguments) -> method.equals("getCachedData") ? data : null);
    }

    private static Optional<Answer> ask(LuckPerms api, String node) { return LuckPermsLookup.ask(LuckPerms.class, api, COOPER, node); }

    @Test
    void anExplicitNoIsToldFromANodeNobodySet() {
        LuckPerms api = luckPerms(CompletableFuture.completedFuture(user(Map.of("atlas.yes", Tristate.TRUE, "atlas.no", Tristate.FALSE))));
        assertEquals(LuckPerms.class.getName(), LuckPermsLookup.SERVICE);
        assertEquals(Optional.of(Answer.GRANTED), ask(api, "atlas.yes"));
        assertEquals(Optional.of(Answer.DENIED), ask(api, "atlas.no"));
        assertEquals(Optional.of(Answer.UNSET), ask(api, "atlas.other"));
    }

    @Test
    void aPlayerItCannotLoadHasNoAnswer() {
        assertEquals(Optional.empty(), ask(luckPerms(CompletableFuture.failedFuture(new IllegalStateException("storage gone"))), "atlas.yes"));
        assertEquals(Optional.empty(), ask(luckPerms(CompletableFuture.completedFuture(null)), "atlas.yes"));
    }
}
