#!/usr/bin/env bash
set -euo pipefail
: "${IMAGE_REPO:?registre/repo requis}" "${GIT_COMMIT:?commit requis}" "${CI_BUILD:?build requis}"
test -s target/code212-projets-1.0.0.jar || { echo "JAR absent" >&2; exit 1; }
test -s target/bom.json || { echo "SBOM absent : exécuter Maven verify en mode en ligne" >&2; exit 1; }
ref="$IMAGE_REPO:$GIT_COMMIT"
case "${IMAGE_MODE:-docker}" in
docker)
    docker build --build-arg "GIT_COMMIT=$GIT_COMMIT" --build-arg "BUILD_NUMBER=$CI_BUILD" -t "$ref" .
    docker push "$ref"
    ;;
crane)
    # Alternative uniquement si Docker indisponible : même base JRE, même JAR et métadonnées.
    : "${BASE_IMAGE:?image JRE de base requise}" "${CRANE_BIN:=crane}"
    tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
    mkdir -p "$tmp/app"; cp target/code212-projets-1.0.0.jar "$tmp/app/code212-projets.jar"
    tar -C "$tmp" -cf "$tmp/layer.tar" app
    "$CRANE_BIN" append --base "$BASE_IMAGE" --new_layer "$tmp/layer.tar" --new_tag "$ref"
    "$CRANE_BIN" mutate "$ref" --tag "$ref" --entrypoint java,-jar,/app/code212-projets.jar --user 10001 --workdir /app --env BIND_ADDRESS=0.0.0.0 --env PORT=8080 --label "org.opencontainers.image.revision=$GIT_COMMIT" --label "org.code212.build=$CI_BUILD"
    ;;
*) echo "mode image inconnu" >&2; exit 2;;
esac
python3 scripts/image_proof.py create --commit "$GIT_COMMIT" --build "$CI_BUILD" --image "$ref" --sbom target/bom.json --file target/provenance.json
python3 scripts/image_proof.py verify --commit "$GIT_COMMIT" --build "$CI_BUILD" --image "$ref" --sbom target/bom.json --file target/provenance.json
