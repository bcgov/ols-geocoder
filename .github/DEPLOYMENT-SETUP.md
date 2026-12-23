# Geocoder CI/CD deployment setup

The GitHub workflow owns PR previews in DEV and main-branch deployments in TEST.
The existing Tekton Pipeline in the `fe3a7e-tools` namespace builds and publishes
the image; GitHub Actions creates a `PipelineRun` explicitly and updates the
target Deployment to the resulting immutable `sha-<commit>` image. PROD remains
Argo CD-managed: a published release opens a review PR changing only
`prod/values.yaml`; merging that PR is what permits Argo CD to reconcile PROD.

DEV is shared across PRs, not an isolated preview namespace. Concurrent PRs can
replace the shared DEV image as each deployment finishes; coordinate DEV reviews
or test one PR at a time.

## Before enabling the workflows

1. Remove the Geocoder Argo CD applications for DEV and TEST so Argo CD no longer
   reconciles the same `geocoder-web` Deployments that GitHub Actions updates.
   **Use a non-cascading/orphaning application deletion, or otherwise preserve
   the OpenShift resources:** this workflow only updates an existing Deployment
   and does not recreate the full Helm release. Verify `deployment/geocoder-web`
   remains before enabling Actions. Keep chart values for reference/rollback and
   leave PROD Argo CD ownership enabled.
2. Ensure the existing `ols-geocoder-deploy` Tekton Pipeline and its BuildConfig
   are installed in `fe3a7e-tools`. The pipeline task must accept the workflow's
   full source commit SHA and unique `sha-<commit>` output image tag.
3. Confirm the `geocoder-sidecar` ImageStream in `fe3a7e-tools` is pullable from
   DEV, TEST, and PROD. Keep the existing namespace image-puller grants.
4. In the `fe3a7e-tools` namespace, create a Secret named
   `maven-artifactory-credentials` with keys `username` and `password`, containing
   a rotated Artifactory credential. The Tekton task reads this Secret and writes
   its generated Maven settings to a Kubernetes Secret, not a ConfigMap.
5. Rotate the Artifactory credential previously embedded in the GitOps pipeline
   values and remove any old `maven-settings` ConfigMap containing that credential
   after confirming the Secret-based pipeline works. Removing a value from Git
   does not revoke it from repository history or already-created cluster objects.

## GitHub settings

Create these GitHub Environments with deployment protection appropriate to the
organization. Never paste credential values into this file or a chat message.

| Environment | Variables | Secret | Scope |
| --- | --- | --- | --- |
| `tools` | `OC_SERVER`; `OC_NAMESPACE=fe3a7e-tools` | `OC_TOKEN` | Start/read Tekton PipelineRuns in tools. The Pipeline's service account performs the in-cluster build. |
| `dev` | `OC_SERVER`; `OC_NAMESPACE=fe3a7e-dev` | `OC_TOKEN` | Update and observe only `deployment/geocoder-web` in DEV. |
| `test` | `OC_SERVER`; `OC_NAMESPACE=fe3a7e-test` | `OC_TOKEN` | Update and observe only `deployment/geocoder-web` in TEST. |
| `prod` | — | `GITOPS_APP_ID`, `GITOPS_APP_PRIVATE_KEY` | GitHub App installed only on `bcgov-c/tenant-gitops-fe3a7e`, with Contents read/write and Pull requests read/write. Require approval for this environment. |

Set repository secrets `LOC_ARTIFACTORY_USERNAME`,
`LOC_ARTIFACTORY_PASSWORD`, and `SONAR_TOKEN`; set repository variables
`SONAR_HOST_URL`, `SONAR_ORG`, and `SONAR_PROJECT_KEY` if Sonar analysis is
enabled. The existing LOC Maven setup action is retained for the private Maven
dependency.

Use separate OpenShift service accounts/tokens for tools, DEV, and TEST. Grant
only the verbs/resources each workflow needs; do not reuse a cluster-admin
credential. GitHub-hosted runners must be able to reach the configured Gold
OpenShift API endpoint.

## Promotion and checks

- Configure `CI/CD Results` as the required status check on `main`.
- A PR must pass Maven/Sonar checks, build a unique image, and roll it out to DEV.
- A push to `main` must pass the same quality job, build the merged commit, and
  roll the exact `sha-<commit>` image out to TEST. Wait for this workflow to
  succeed and complete UAT before publishing the GitHub release for that commit.
- Release publication verifies the commit is on `main` and has a successful
  main CI/CD run, then opens/updates a GitOps PR pointing PROD at that same
  immutable image tag. Review and merge the GitOps PR; Argo CD performs PROD
  reconciliation. The release workflow does not connect to the PROD cluster.
- Fork PRs fail the fork gate because the workflow requires private Maven and
  OpenShift credentials. Review fork changes and re-open them from a trusted
  in-repository branch before running the privileged pipeline.

The Geocoder OpenAPI-spec and docs workflows remain separate from application
deployment. PROD image promotion is intentionally not a direct `oc` deployment.