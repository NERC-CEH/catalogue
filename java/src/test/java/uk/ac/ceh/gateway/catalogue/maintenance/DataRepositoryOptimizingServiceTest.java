package uk.ac.ceh.gateway.catalogue.maintenance;

import com.google.common.eventbus.EventBus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.scheduling.annotation.Scheduled;
import uk.ac.ceh.components.datastore.DataRepository;
import uk.ac.ceh.components.datastore.DataRepositoryException;
import uk.ac.ceh.components.datastore.git.GitDataRepository;
import uk.ac.ceh.gateway.catalogue.model.CatalogueUser;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class DataRepositoryOptimizingServiceTest {

    @Mock
    private GitDataRepository<CatalogueUser> repo;
    @TempDir
    private File datastore;
    private Path packDirectory;
    private DataRepositoryOptimizingService service;

    @BeforeEach
    public void setup() throws IOException {
        packDirectory = Files.createDirectories(datastore.toPath().resolve(".git/objects/pack"));
        this.service = new DataRepositoryOptimizingService(this.repo, datastore);
    }

    @Test
    public void checkThatDateGetsSetOnOptimization() throws DataRepositoryException {
        //When
        service.performOptimization();

        //Then
        assertThat(service.getLastOptimized(), notNullValue());
    }

    @Test
    public void checkThatDateDoesntPersistIfNotUsingAGitRepo()throws DataRepositoryException {
        //Given
        @SuppressWarnings("unchecked")
        DataRepository<CatalogueUser> repo = mock(DataRepository.class); // Not a Git repository
        DataRepositoryOptimizingService service = new DataRepositoryOptimizingService(repo, datastore);

        //When
        service.performOptimization();

        //Then
        assertThat(service.getLastOptimized(), nullValue());
    }

    @Test
    public void checkThatOptimizesWhenCalled() throws DataRepositoryException {
        //When
        service.performOptimization();

        //Then
        verify(repo).optimize();
    }

    @Test
    @DisplayName("Passes when every pack has its index and HEAD resolves")
    public void passesWithIndexedPacks() throws Exception {
        //Given
        Files.createFile(packDirectory.resolve("pack-aaa.pack"));
        Files.createFile(packDirectory.resolve("pack-aaa.idx"));
        Files.createFile(packDirectory.resolve("pack-aaa.bitmap"));

        //When
        service.performOptimization();

        //Then
        verify(repo).getLatestRevision();
        assertThat(service.getLastOptimized(), notNullValue());
    }

    @Test
    @DisplayName("A real gc on a real datastore passes the check, and leaves an indexed pack behind")
    public void realGcPassesCheck(@TempDir File realDatastore) throws Exception {
        //Given
        // Typed as the interface: GitDataRepository's own submitData signature names JGit types,
        // which are runtime-only here
        DataRepository<CatalogueUser> gitRepo = new GitDataRepository<>(realDatastore, CatalogueUser::new, new EventBus());
        try {
            CatalogueUser user = new CatalogueUser("test", "test@ceh.ac.uk");
            for (int i = 0; i < 3; i++) {
                String id = "doc" + i;
                gitRepo.submitData(id + ".meta", o -> o.write(("meta-" + id).getBytes()))
                    .commit(user, "commit " + id);
            }
            DataRepositoryOptimizingService realService = new DataRepositoryOptimizingService(gitRepo, realDatastore);

            //When
            realService.performOptimization();

            //Then
            assertThat(realService.getLastOptimized(), notNullValue());
            List<String> packFiles;
            try (Stream<Path> files = Files.list(realDatastore.toPath().resolve(".git/objects/pack"))) {
                packFiles = files.map(f -> f.getFileName().toString()).toList();
            }
            String pack = packFiles.stream().filter(f -> f.endsWith(".pack")).findFirst().orElseThrow();
            assertThat(packFiles, hasItem(pack.replace(".pack", ".idx")));
        } finally {
            ((GitDataRepository<CatalogueUser>) gitRepo).close();
        }
    }

    @Test
    @DisplayName("Fails, naming the pack, when gc leaves a pack without its index (dri-one #340)")
    public void failsOnPackWithoutIndex() throws Exception {
        //Given: the state an interrupted gc left on 2026-09-01
        Files.createFile(packDirectory.resolve("pack-aaa.pack"));
        Files.createFile(packDirectory.resolve("pack-aaa.idx"));
        Files.createFile(packDirectory.resolve("pack-bbb.pack"));
        Files.createFile(packDirectory.resolve("pack-bbb.idx.new"));

        //When
        DataRepositoryException ex = assertThrows(DataRepositoryException.class, service::performOptimization);

        //Then
        assertThat(ex.getMessage(), containsString("pack-bbb.pack"));
        assertThat(ex.getMessage(), not(containsString("pack-aaa.pack")));
        assertThat(service.getLastOptimized(), nullValue());
    }

    @Test
    @DisplayName("Fails when HEAD no longer resolves after gc")
    public void failsWhenHeadDoesNotResolve() throws Exception {
        //Given
        DataRepositoryException cause = new DataRepositoryException("Missing unknown 1234");
        when(repo.getLatestRevision()).thenThrow(cause);

        //When
        DataRepositoryException ex = assertThrows(DataRepositoryException.class, service::performOptimization);

        //Then
        assertThat(ex.getMessage(), containsString("HEAD"));
        assertThat(ex.getCause(), equalTo(cause));
        assertThat(service.getLastOptimized(), nullValue());
    }

    @Test
    @DisplayName("Fails when the pack directory is missing")
    public void failsWhenPackDirectoryMissing() throws Exception {
        //Given
        Files.delete(packDirectory);

        //When / Then
        assertThrows(DataRepositoryException.class, service::performOptimization);
        assertThat(service.getLastOptimized(), nullValue());
    }

    @Test
    @DisplayName("The scheduled gc is off unless an environment opts in, in both the shipped properties and the annotation's fallback")
    public void scheduledGcIsOffByDefault() throws NoSuchMethodException {
        Scheduled scheduled = DataRepositoryOptimizingService.class
            .getMethod("performOptimization")
            .getAnnotation(Scheduled.class);
        assertThat(scheduled.cron(), equalTo("${data.repository.optimize.cron:-}"));

        new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .run(context -> assertThat(
                context.getEnvironment().getProperty("data.repository.optimize.cron"),
                equalTo("-")
            ));
    }
}
