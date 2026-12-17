#!/usr/bin/env bash
# Upgrade an EUS OpenShift cluster from 4.18 to 4.22 through 4.20.
# Resumable: patches and deletions are idempotent; re-run after any interruption.
#
# Usage: ./scripts/upgrade-openshift-to-422.sh [--dry-run]
#   --dry-run  print the commands without changing the cluster
set -euo pipefail

TARGET_MINOR="${TARGET_MINOR:-4.22}"
DRY_RUN=0
[ "${1:-}" = "--dry-run" ] && DRY_RUN=1

run() {
  printf '+ %s\n' "$*"
  if [ "$DRY_RUN" -eq 0 ]; then
    "$@"
  fi
}

version() {
  oc get clusterversion version -o jsonpath='{.status.desired.version}'
}

log() {
  printf '\n=== %s ===\n' "$*"
}

snapshot() {
  local dir="/tmp/payu-ocp-upgrade/$(date +%Y%m%d-%H%M%S)"
  mkdir -p "$dir"
  oc get nodes -o wide > "$dir/nodes.txt"
  oc get clusterversion -o yaml > "$dir/clusterversion.yaml"
  oc get clusteroperator > "$dir/clusteroperators.txt"
  oc get csv -A > "$dir/csv.txt"
  printf 'Pre-change snapshot: %s\n' "$dir"
}

admin_ack() {
  log 'Acknowledge Kubernetes 1.32 API removals (4.18 -> 4.19)'
  run oc -n openshift-config patch cm admin-acks \
    --patch '{"data":{"ack-4.18-kube-1.32-api-removals-in-4.19":"true"}}' --type=merge
}

boot_image_opt_out() {
  log 'Keep 4.18 default: do not opt into managed boot images on AWS/GCP'
  run oc patch machineconfiguration cluster --type=merge \
    -p '{"spec":{"managedBootImages":{"machineManagers":[]}}}'
}

admin_ack_420() {
  log 'Acknowledge admissionregistration.k8s.io/v1beta1 removals (4.19 -> 4.20)'
  run oc -n openshift-config patch cm admin-acks \
    --patch '{"data":{"ack-4.19-admissionregistration-v1beta1-api-removals-in-4.20":"true"}}' --type=merge
}

upgrade_odf_subscriptions() {
  log 'Upgrade ODF CSVs that block the next minor upgrade'
  local sub channel minor
  minor=$(version | cut -d. -f1-2)
  for sub in odf-operator odf-dependencies; do
    oc get subscription "$sub" -n openshift-storage >/dev/null 2>&1 || continue
    channel=$(oc get subscription "$sub" -n openshift-storage -o jsonpath='{.spec.channel}')
    [ "$channel" = "stable-$minor" ] && continue
    run oc patch subscription "$sub" -n openshift-storage --type=merge -p "{\"spec\":{\"channel\":\"stable-$minor\"}}"
  done
}


remove_blocking_operators() {
  log 'Remove CSVs that block minor upgrades'
  local csvs
  csvs=$(oc get csv -A -o json 2>/dev/null \
    | jq -r '.items[] | select(.metadata.name | startswith("elasticsearch-operator.")) | .metadata.namespace + " " + .metadata.name')
  if [ -z "$csvs" ]; then
    echo 'No elasticsearch-operator CSV found.'
    return
  fi
  echo "$csvs" | while read -r ns name; do
    local sub
    sub=$(oc get subscription -n "$ns" -o json 2>/dev/null \
      | jq -r --arg n "${name%.*}" '.items[] | select(.spec.name == $n) | .metadata.name')
    if [ -n "$sub" ]; then
      run oc delete subscription "$sub" -n "$ns" --ignore-not-found --wait=false
    fi
    run oc delete csv "$name" -n "$ns" --ignore-not-found --wait=false
  done
}

wait_upgradeable() {
  log 'Wait for CVO to report the cluster upgradeable'
  local deadline=$((SECONDS + 600))
  while [ "$SECONDS" -lt "$deadline" ]; do
    if ! oc adm upgrade | grep -q 'Upgradeable=False'; then
      return 0
    fi
    sleep 15
  done
  oc adm upgrade
  echo 'Cluster is not upgradeable; resolve the reported blockers before re-running.' >&2
  return 1
}
wait_mcp_ready() {
  log 'Wait for machine config pools to finish updating'
  local deadline=$((SECONDS + 3600)) pending
  while [ "$SECONDS" -lt "$deadline" ]; do
    pending=$(oc get mcp --no-headers 2>/dev/null | awk '$3 != "True" || $4 != "False" || $5 != "False" {print $1}' | paste -sd, -)
    [ -z "$pending" ] && return 0
    printf 'MCP updating: %s\n' "$pending"
    sleep 30
  done
  echo 'Timed out waiting for machine config pools' >&2
  return 1
}


wait_stable() {
  local want="$1"
  local deadline=$((SECONDS + 10800))
  log "Wait for cluster to stabilize at ${want}"
  while [ "$SECONDS" -lt "$deadline" ]; do
    local current progressing available
    current=$(version)
    progressing=$(oc get clusterversion version -o json | jq -r '.status.conditions[] | select(.type == "Progressing") | .status')
    available=$(oc get clusterversion version -o json | jq -r '.status.conditions[] | select(.type == "Available") | .status')
    printf '%s current=%s Progressing=%s Available=%s\n' "$(date +%H:%M:%S)" "$current" "$progressing" "$available"
    if [ "$current" = "$want" ] && [ "$progressing" = "False" ] && [ "$available" = "True" ]; then
      return 0
    fi
    sleep 30
  done
  echo "Timed out waiting for ${want}" >&2
  return 1
}

upgrade_to_minor() {
  local minor="$1"
  log "Upgrade to ${minor}"
  wait_mcp_ready
  upgrade_odf_subscriptions
  wait_upgradeable
  run oc adm upgrade channel "eus-${minor}"
  sleep 30
  local current target
  while :; do
    current=$(version)
    if [[ "$current" == "$minor".* ]]; then
      printf 'Reached %s\n' "$current"
      return 0
    fi
    target=$(oc adm upgrade | awk '/^Recommended updates:/{seen=1;next} seen && /^[[:space:]]*[0-9]+\.[0-9]+\.[0-9]+/{print $1; exit}')
    if [ -z "$target" ] || [ "$target" = "$current" ]; then
      oc adm upgrade
      echo "No newer recommended release for ${minor}; check channel rollout or update graph." >&2
      return 1
    fi
    printf 'Target release: %s\n' "$target"
    run oc adm upgrade --to="$target"
    wait_stable "$target"
  done
}

log "Preflight: current version $(version), target ${TARGET_MINOR}"
run oc whoami
run oc adm upgrade
if [ "$DRY_RUN" -eq 0 ]; then
  snapshot
fi

# Preconditions for each y-stream hop; idempotent on re-run.
admin_ack
boot_image_opt_out
remove_blocking_operators
admin_ack_420
upgrade_odf_subscriptions

if [ "$DRY_RUN" -eq 1 ]; then
  echo 'Dry run complete; no changes applied.'
  exit 0
fi

wait_upgradeable

# EUS-to-EUS path: one y-stream hop per even minor version.
for minor in 4.20 "$TARGET_MINOR"; do
  current=$(version)
  case "$current" in
    "$minor".*) echo "Already at ${minor}; skipping." ;;
    *) upgrade_to_minor "$minor" ;;
  esac
done

log 'Verification'
oc get clusterversion
oc get clusteroperator
oc get mcp
oc get nodes
