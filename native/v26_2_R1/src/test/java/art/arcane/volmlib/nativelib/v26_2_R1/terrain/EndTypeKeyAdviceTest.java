package art.arcane.volmlib.nativelib.v26_2_R1.terrain;

import net.bytebuddy.agent.ByteBuddyAgent;
import net.bytebuddy.agent.builder.AgentBuilder;
import net.bytebuddy.agent.builder.ResettableClassFileTransformer;
import net.bytebuddy.asm.Advice;
import net.bytebuddy.matcher.ElementMatchers;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import java.lang.instrument.Instrumentation;

import static org.junit.Assert.assertSame;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class EndTypeKeyAdviceTest {
    private static final ResourceKey<LevelStem> OWN = ResourceKey.create(Registries.LEVEL_STEM, Identifier.parse("iris:gate"));
    private final Instrumentation instrumentation = ByteBuddyAgent.install();
    private ChunkGenerator generator;
    private ResettableClassFileTransformer hook;

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Before
    public void install() {
        generator = mock(ChunkGenerator.class);
        mock(ServerLevel.class);
        hook = new AgentBuilder.Default()
                .disableClassFormatChanges()
                .with(AgentBuilder.RedefinitionStrategy.RETRANSFORMATION)
                .type(ElementMatchers.is(ServerLevel.class))
                .transform((builder, type, loader, module, domain) -> builder.visit(Advice.withCustomMapping()
                        .bind(NativeGenerationHooks.GeneratorClassName.class, generator.getClass().getName())
                        .to(NativeWorldLifecycle.EndTypeKeyAdvice.class).on(ElementMatchers.named("getTypeKey"))))
                .installOn(instrumentation);
    }

    @After
    public void remove() {
        hook.reset(instrumentation, AgentBuilder.RedefinitionStrategy.RETRANSFORMATION);
    }

    @Test
    public void aGeneratedEndIsOfTheKindEnd() {
        assertSame(LevelStem.END, level(generator, true).getTypeKey());
    }

    @Test
    public void otherWorldsKeepTheirKind() {
        assertSame(OWN, level(generator, false).getTypeKey());
        assertSame(OWN, level(mock(FlatLevelSource.class), true).getTypeKey());
        assertSame(OWN, level(null, true).getTypeKey());
    }

    private static ServerLevel level(ChunkGenerator generator, boolean end) {
        DimensionType type = mock(DimensionType.class);
        when(type.hasEnderDragonFight()).thenReturn(end);
        ServerLevel level = mock(ServerLevel.class);
        doReturn(OWN).when(level).getTypeKey();
        when(level.dimensionType()).thenReturn(type);
        if (generator != null) {
            ServerChunkCache chunks = mock(ServerChunkCache.class);
            when(chunks.getGenerator()).thenReturn(generator);
            when(level.getChunkSource()).thenReturn(chunks);
        }
        return level;
    }
}
