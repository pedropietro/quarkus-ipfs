# Publish to Maven Central

Quarkus Nabu uses the `io.quarkiverse.nabu` namespace. Before its first publication, arrange access to the new namespace in Central Portal. Previous releases through `1.0.1` were published as `io.github.pedropietro:quarkus-ipfs`. [Namespace verification](https://central.sonatype.org/register/namespace/)

The bundle contains `quarkus-nabu`, `quarkus-nabu-deployment`, `quarkus-nabu-upstream`, and `quarkus-nabu-parent`.

## Publish a tagged release manually

Configure these GitHub Actions secrets with a Central Portal token that can publish to `io.quarkiverse.nabu` and a release key whose public key is available from a supported keyserver. [Portal token](https://central.sonatype.org/publish/generate-portal-token/) · [Signing keys](https://central.sonatype.org/publish/requirements/gpg/)

| Secret | Value |
| --- | --- |
| `MAVEN_CENTRAL_USERNAME` | Username generated with the Central Portal token. |
| `MAVEN_CENTRAL_PASSWORD` | Password generated with the Central Portal token. |
| `MAVEN_GPG_KEY` | ASCII-armored secret key from `gpg --armor --export-secret-keys <fingerprint>`, including the header, footer, and line breaks. |
| `MAVEN_GPG_PASSPHRASE` | Passphrase of the exported key, if protected. |

Update the Maven reactor version on `main` before tagging. Run `./mvnw -B versions:set -DnewVersion=VERSION -DgenerateBackupPoms=false` from the project root with the chosen release version and include the POM changes in the release preparation PR.

Once the version bump is on `main`, create and push the matching tag from a checkout of that commit. Pushing the tag does not publish to Maven Central.

```sh
version=VERSION # Replace with the release version.
git tag -a "v$version" -m "Release $version"
git push origin "v$version"
```

Open **Actions**, select **Publish to Maven Central**, and choose **Run workflow** from `main`. Set `release_tag` to the tag and leave `deployment_id` empty. The workflow checks out that tag. The tag must match `vMAJOR.MINOR.PATCH`, point at a commit reachable from `main`, and match the Maven version in that commit. It runs the JVM and native jobs from `Build` on that tag, signs the artifacts, and waits for Central Portal to publish them. After publication, the workflow builds an independent Quarkus application as a JAR and a Mandrel 25 Linux executable, each with its own empty Maven cache. Both run a block write and read by CID through the CDI bean. For v0.8.0 and later, the workflow also tests the published artifacts against an authenticated Kubo API behind an HTTPS proxy with the embedded node disabled. [Publication workflow](../.github/workflows/publish-central.yml)

The Build workflow retries Maven verification once after 15 seconds if Maven reports HTTP 429, 502, 503, or 504 while transferring an artifact. Test failures and persistent transfer errors fail the build. This retry runs before signing and upload.

## Recover a publication before upload

If a manual publish stops before upload, select **Re-run all jobs** on that run. This rebuilds JVM and native artifacts for the same tag. The workflow permits the first upload when GitHub Actions confirms that the publication job or the upload step was skipped in every prior attempt for that tag, including older tag-triggered runs.

A completed or uncertain upload blocks another upload. If the upload step started and the deployment ID is missing, check the [Central Portal deployments](https://central.sonatype.com/publishing/deployments) for the release name. If a deployment exists, continue by ID. If GitHub history is missing or incomplete, confirm the release status in the Portal before taking any manual action. GitHub run history covers uploads done by this workflow. Check the Portal before rerunning if someone may have uploaded the bundle manually.

## Resume an existing deployment

The upload step records the deployment ID in its log, the run summary, and the `central-deployment-vMAJOR.MINOR.PATCH` artifact. The artifact contains the tag and ID.

If the wait times out, the run summary includes the last reported Central state and a command that resumes the same deployment. If the wait or cache check stops after upload, open **Actions**, select **Publish to Maven Central**, then choose **Run workflow** from `main`. Enter the original tag in `release_tag` and its deployment UUID in `deployment_id`. This mode queries the existing deployment, checks the published coordinates against the tag, and reruns the empty-cache check. It skips signing and upload.

Check any deployment validation errors in the Portal using that ID. [Central Portal deployments](https://central.sonatype.com/publishing/deployments)

## Prepare the bundle manually

Use Java 21 or newer, the Maven Wrapper, and the GPG key you use for Maven Central releases. Make its public key discoverable using a key server supported by Central Portal. [Signing requirements](https://central.sonatype.org/publish/requirements/#sign-files-with-gpgpgp)

Run the build from the release checkout.

```sh
./mvnw -B clean verify
./mvnw -B -Pcentral-release -DperformRelease=true -DskipTests clean deploy
```

On PowerShell, replace `./mvnw` with `.\mvnw.cmd`.

The `central-release` profile attaches Javadoc, signs the Maven artifacts, and creates `target/central-publishing/central-bundle.zip` for manual upload. The usual Maven build also attaches the source JARs. `-DperformRelease=true` limits the release reactor to the four published modules.

## Upload and verify manually

Upload the bundle in Central Portal. Review the validation results and confirm the publication there. Once the Portal reports the deployment as published, run the functional consumer check with the published extension version in `version` and its Quarkus BOM version. Run these commands from the source checkout using Bash and Python 3 on Linux, or WSL on Windows.

~~~sh
bash .github/central-consumer/verify.sh "$version" 4.0.0 jvm

QUARKUS_NATIVE_CONTAINER_BUILD=true \
QUARKUS_NATIVE_BUILDER_IMAGE=quay.io/quarkus/ubi10-quarkus-mandrel-builder-image:jdk-25 \
  bash .github/central-consumer/verify.sh "$version" 4.0.0 native
~~~

Each invocation copies the consumer into its own temporary directory and starts with an empty local Maven repository. The JVM invocation launches the packaged JAR. The native invocation requires Docker for the container build shown above and launches the resulting Linux executable. Both verify the expected CID and compare the recovered binary bytes with the original payload. In native mode for the published 0.5.0 artifacts, the script activates a compatibility profile that adds Quarkus Netty for its runtime initialization rules. The 0.6.0 extension declares this dependency itself.

For v0.8.0 and later, use the `kubo-https` scenario to verify authenticated UnixFS import and readback with the embedded node disabled. Use `kubo` to verify the v0.7.x releases over HTTP. The script starts Kubo and runs the packaged consumer on an isolated Docker network. Both invocations start with their own empty Maven repository.

~~~sh
bash .github/central-consumer/verify.sh "$version" 4.0.0 jvm kubo-https

QUARKUS_NATIVE_CONTAINER_BUILD=true \
QUARKUS_NATIVE_BUILDER_IMAGE=quay.io/quarkus/ubi10-quarkus-mandrel-builder-image:jdk-25 \
  bash .github/central-consumer/verify.sh "$version" 4.0.0 native kubo-https
~~~

The HTTPS scenario requires OpenSSL and runs a reverse proxy that exercises CA trust, hostname verification, trailers, redirects and authentication. It also imports and reads empty and 96 MiB files with a 64 MiB heap, verifying the size and SHA-256 of each file. For v0.9.0 and later, the HTTPS scenario also rotates the proxy CA in the running consumer and checks that active uploads and downloads finish. Starting with v0.10.0, the scenario uses periodic TLS reload and verifies readiness recovery over the same HTTPS connection path. It also compares directory names, order, and CIDs with authenticated `ipfs ls` for empty and nested directories and Unicode names. Starting with v0.11.0, the scenario also verifies the shared listing deadline and cancellation in each RPC. Starting with v0.14.0, it verifies early HTTP 413 and cancellation during a paused upload against an authenticated HTTPS test peer. The peer observes the connection close and accepts a new upload before the original source is released. Starting with v0.15.0, this scenario also runs 20 HTTP 413 rejections and 20 cancellations through Nginx HTTPS and checks completion of a concurrent transfer. The default consumer scenario compares Unicode names and CIDs against `ipfs ls` for HAMT directories with multiple shard levels. Starting with v0.16.0, it also compares lookup results with `ipfs resolve` for Unicode names, hash collisions and an absent entry. Starting with v0.17.0, the consumer writes HAMT directories with fanout 8 and 256 and verifies names and CIDs with Kubo `ipfs ls` and `ipfs resolve`. Starting with v0.18.0, it uses the returned CID and `Tsize` to compose a nested HAMT with a repeated multiblock file CID and checks the cumulative size of every link with `ipfs dag get`.

[Manual bundle upload](https://central.sonatype.org/publish/publish-portal-upload/)

The original GitHub `v0.1.0` tag identifies the experimental source release. The Maven Central artifacts for that version were built from commit `c4c57d3`. [GitHub release notes](https://github.com/pedropietro/quarkus-ipfs/releases/tag/v0.1.0)

The runtime transitives include the pinned libp2p stack from JitPack. The release POM declares that repository for Maven consumers. Add JitPack explicitly if your build tool or repository manager only uses repositories declared in your application.
