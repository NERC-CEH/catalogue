package uk.ac.ceh.gateway.catalogue.maintenance;

import lombok.ToString;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import uk.ac.ceh.components.datastore.DataRepository;
import uk.ac.ceh.components.datastore.DataRepositoryException;
import uk.ac.ceh.components.datastore.DataRevision;
import uk.ac.ceh.components.datastore.git.GitDataRepository;
import uk.ac.ceh.gateway.catalogue.model.CatalogueUser;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.stream.Stream;

@Slf4j
@Service
@ToString
public class DataRepositoryOptimizingService {
    private static final String PACK_SUFFIX = ".pack";
    private static final String INDEX_SUFFIX = ".idx";

    private final DataRepository<CatalogueUser> repo;
    private final Path packDirectory;
    private Date lastOptimized;

    public DataRepositoryOptimizingService(
        DataRepository<CatalogueUser> repo,
        @Value("${data.repository.location}") File dataRepositoryLocation
    ) {
        this.repo = repo;
        // GitDataRepository always uses <location>/.git as its git dir
        this.packDirectory = dataRepositoryLocation.toPath().resolve(".git/objects/pack");
        log.info("Creating");
    }

    /**
     * Runs a git {@code gc} on the datastore, then checks that the datastore can still be read.
     *
     * <p>gc repacks and <em>prunes loose objects</em>. On the shared SMB-mounted datastore, a request
     * reading a loose object can open it just as gc removes it and fail with
     * {@code FileNotFoundException ... (Resource busy)} (EBUSY), which users see as an error. An
     * interrupted gc can also leave a pack without its index, which took the catalogue down on
     * 2026-09-01 (dri-one #340).</p>
     *
     * <p>So the schedule is off by default ({@code data.repository.optimize.cron} is {@code -},
     * Spring's disabled-cron marker). An environment turns it on only when its datastore is on
     * storage nothing else writes to. The manual trigger on {@code MaintenanceController} works
     * either way.</p>
     *
     * <p>A successful run logs its duration. If the check afterwards fails, it throws, so the
     * scheduler logs ERROR, the manual trigger returns 500, and {@link #getLastOptimized()} stays
     * unchanged.</p>
     */
    @Scheduled(cron = "${data.repository.optimize.cron:-}")
    public void performOptimization() throws DataRepositoryException {
        if(repo instanceof GitDataRepository) {
            GitDataRepository<CatalogueUser> gitRepo =  (GitDataRepository<CatalogueUser>) repo;
            log.info("DataRepository Optimization Start");
            long start = System.nanoTime();
            gitRepo.optimize();
            int packs = verifyRepository();
            log.info("DataRepository Optimization complete in {} ms: {} pack(s) indexed, HEAD resolves",
                (System.nanoTime() - start) / 1_000_000, packs);
            this.lastOptimized = Calendar.getInstance().getTime();
        }
        else {
            log.info("Ignoring request to optimize: Not using a git repository");
        }
    }

    /**
     * Checks that every pack has its index (a pack without one is the half-written state an
     * interrupted gc leaves) and that {@code HEAD} still resolves to a readable commit.
     *
     * @return the number of packs checked
     */
    private int verifyRepository() throws DataRepositoryException {
        List<Path> packs;
        try (Stream<Path> files = Files.list(packDirectory)) {
            packs = files
                .filter(file -> file.getFileName().toString().endsWith(PACK_SUFFIX))
                .toList();
        } catch (IOException ex) {
            throw new DataRepositoryException("Post-gc check could not list " + packDirectory, ex);
        }

        List<String> unindexed = packs.stream()
            .filter(pack -> !Files.isRegularFile(indexFor(pack)))
            .map(pack -> pack.getFileName().toString())
            .sorted()
            .toList();
        if (!unindexed.isEmpty()) {
            throw new DataRepositoryException(
                "Post-gc check failed: pack(s) without an index in " + packDirectory + ": " + unindexed);
        }

        try {
            // Resolves HEAD and parses the commit, so it reads through a pack index.
            // Null only for a datastore with no commits yet.
            repo.getLatestRevision();
        } catch (DataRepositoryException ex) {
            throw new DataRepositoryException("Post-gc check failed: HEAD does not resolve", ex);
        }
        return packs.size();
    }

    private static Path indexFor(Path pack) {
        String name = pack.getFileName().toString();
        return pack.resolveSibling(name.substring(0, name.length() - PACK_SUFFIX.length()) + INDEX_SUFFIX);
    }

    public Date getLastOptimized() {
        if (this.lastOptimized != null) {
            return new Date(this.lastOptimized.getTime());
        } else {
            return null;
        }
    }

    public DataRevision<CatalogueUser> getLatestRevision() throws DataRepositoryException {
        return this.repo.getLatestRevision();
    }
}
