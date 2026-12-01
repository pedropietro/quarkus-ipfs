package io.quarkiverse.ipfs.it;

import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.TimeoutException;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Response;

import io.quarkiverse.ipfs.runtime.DagService;

/** Lets packaged tests cancel the future returned by a public listing method. */
@Singleton
@Path("/unixfs-listing-probe/{cid}")
public class UnixFsListingProbe {
    private final ConcurrentMap<String, CompletableFuture<?>> listings = new ConcurrentHashMap<>();

    @Inject
    DagService dag;

    @POST
    public CompletionStage<Response> list(@PathParam("cid") String cid, @QueryParam("entries") boolean entries) {
        var listing = listings.computeIfAbsent(cid, key -> entries ? dag.listDirectoryEntries(key) : dag.listDirectory(key));
        return listing.handle((result, failure) -> {
            listings.remove(cid, listing);
            return switch (failure) {
                case null -> Response.ok(result.toString()).build();
                case TimeoutException ignored -> Response.status(504).build();
                case CancellationException ignored -> Response.status(409).build();
                default -> Response.serverError().entity(failure.toString()).build();
            };
        });
    }

    @DELETE
    public Response cancel(@PathParam("cid") String cid) {
        var listing = listings.get(cid);
        return listing != null && listing.cancel(true) ? Response.noContent().build() : Response.status(404).build();
    }
}
