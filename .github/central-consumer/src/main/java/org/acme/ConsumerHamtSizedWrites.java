package org.acme;

import java.io.ByteArrayInputStream;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import io.quarkiverse.ipfs.runtime.DagService;
import io.quarkiverse.ipfs.runtime.DagService.DirectoryLink;

@Singleton
class ConsumerHamtSizedWrites implements ConsumerHamtWriter.SizedWrites {
    @Inject
    DagService dag;

    @Override
    public DirectoryLink addFile(byte[] bytes) throws Exception {
        return dag.addFileWithSize(new ByteArrayInputStream(bytes)).get(15, TimeUnit.SECONDS);
    }

    @Override
    public DirectoryLink makeDirectory(Map<String, DirectoryLink> entries, int fanout) throws Exception {
        return dag.makeHamtDirectoryWithSize(entries, fanout).get(15, TimeUnit.SECONDS);
    }
}
