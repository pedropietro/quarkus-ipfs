package io.quarkiverse.ipfs.it;

import static jakarta.ws.rs.core.MediaType.APPLICATION_OCTET_STREAM;
import static jakarta.ws.rs.core.MediaType.TEXT_PLAIN;

import java.sql.SQLException;

import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;

@Path("/acervo/imports/{id}")
@Produces(TEXT_PLAIN)
public class AcervoImportsResource {

    @Inject
    TransactionalImporter importer;

    @POST
    @Consumes(APPLICATION_OCTET_STREAM)
    public String importFile(@PathParam("id") String id, @QueryParam("rollback") boolean rollback, byte[] bytes)
            throws SQLException {
        try {
            return importer.importFile(id, bytes, rollback);
        } catch (TransactionalImporter.RollbackImport imported) {
            return imported.cid;
        }
    }

    @GET
    @Path("/notes")
    public String countNotes(@PathParam("id") String id) throws SQLException {
        return Integer.toString(importer.countNotes(id));
    }
}
