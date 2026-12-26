#!/usr/bin/env bash
# Upgrade an EUS OpenShift cluster from 4.18 to 4.22 through 4.20.
# Also cleans non-ODF operators/stack and scales down worker-gpu pools.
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

scale_down_gpu_workers() {
  log 'Scale down worker-gpu machine sets'
  local ma ms
  while read -r ma; do
    [ -n "$ma" ] || continue
    run oc delete machineautoscaler "$ma" -n openshift-machine-api --ignore-not-found --wait=false
  done < <(oc get machineautoscaler -n openshift-machine-api -o json 2>/dev/null \
    | jq -r '.items[] | select((.metadata.name | test("worker-gpu")) or ((.spec.scaleTargetRef.name // "") | test("worker-gpu"))) | .metadata.name' || true)
  while read -r ms; do
    [ -n "$ms" ] || continue
    if [ "$(oc get machineset "$ms" -n openshift-machine-api -o jsonpath='{.spec.replicas}' 2>/dev/null || true)" != "0" ]; then
      run oc scale machineset "$ms" -n openshift-machine-api --replicas=0
    fi
  done < <(oc get machineset -n openshift-machine-api -o json 2>/dev/null \
    | jq -r '.items[] | select(.metadata.name | test("worker-gpu")) | .metadata.name' || true)
}

delete_cr_instances() {
  local res="$1" items ns name
  items=$(oc get "$res" -A -o json 2>/dev/null \
    | jq -r '.items[]? | [.metadata.namespace // "", .metadata.name] | @tsv' 2>/dev/null || true)
  while IFS=$'\t' read -r ns name; do
    [ -n "$name" ] || continue
    if [ -n "$ns" ]; then
      run oc patch "$res" "$name" -n "$ns" --type=merge -p '{"metadata":{"finalizers":null}}'
      run oc delete "$res" "$name" -n "$ns" --ignore-not-found --wait=false
    else
      run oc patch "$res" "$name" --type=merge -p '{"metadata":{"finalizers":null}}'
      run oc delete "$res" "$name" --ignore-not-found --wait=false
    fi
  done <<< "$items"
}

list_cleanup_namespaces() {
  {
    oc get namespace -o json 2>/dev/null | jq -r '.items[].metadata.name' \
      | grep -E '^(nvidia-gpu-operator|istio-system|knative-.*|redhat-ods-.*|rhods-.*|ic-.*|showroom-.*|user[0-9]+|openshift-(gitops|nfd|distributed-tracing|operators-redhat|pipelines))$' || true
    oc get subscription -A -o json 2>/dev/null \
      | jq -r '.items[] | select((.metadata.namespace | test("^(openshift-storage|cert-manager(-.*)?)$")) | not) | .metadata.namespace' || true
  } | awk 'NF' | sort -u
}

list_non_odf_crds() {
  {
    oc get csv -A -o json 2>/dev/null \
      | jq -r '.items[] | select((.metadata.namespace | test("^(openshift-storage|openshift-operator-lifecycle-manager|cert-manager(-.*)?)$")) | not) | .spec.customresourcedefinitions.owned[]?.name' || true
    oc get crd -o json 2>/dev/null \
      | jq -r '.items[] | select(
          (.spec.group | test("^(argoproj\\.io|tekton\\.dev|triggers\\.tekton\\.dev|operator\\.tekton\\.dev|pipelinesascode\\.tekton\\.dev|pipelines\\.openshift\\.io|resolution\\.tekton\\.dev)$")) or
          (.spec.group | endswith("opendatahub.io")) or
          (.spec.group | test("^(serving\\.kserve\\.io|kueue\\.x-k8s\\.io|ray\\.io|workload\\.codeflare\\.dev|kubeflow\\.org)$")) or
          (.spec.group | test("^(serving\\.knative\\.dev|networking\\.internal\\.knative\\.dev|caching\\.internal\\.knative\\.dev|autoscaling\\.internal\\.knative\\.dev|operator\\.knative\\.dev|operator\\.serverless\\.openshift\\.io|eventing\\.knative\\.dev|messaging\\.knative\\.dev|sources\\.knative\\.dev|flows\\.knative\\.dev)$")) or
          (.spec.group | test("^(networking\\.istio\\.io|security\\.istio\\.io|extensions\\.istio\\.io|telemetry\\.istio\\.io|maistra\\.io|federation\\.maistra\\.io|authentication\\.maistra\\.io|rbac\\.maistra\\.io|kiali\\.io)$")) or
          (.spec.group | test("^(authorino\\.kuadrant\\.io|operator\\.authorino\\.kuadrant\\.io)$")) or
          (.spec.group | test("^(controller\\.devfile\\.io|workspace\\.devfile\\.io)$")) or
          (.spec.group | test("^(jaegertracing\\.io|logging\\.openshift\\.io|nfd\\.openshift\\.io|nvidia\\.com|resource\\.nvidia\\.com)$")) or
          (.metadata.name == "odhquickstarts.console.openshift.io")
        ) | .metadata.name' || true
  } | awk 'NF' | sort -u
}

wait_non_odf_csvs_gone() {
  [ "$DRY_RUN" -eq 0 ] || return 0
  local deadline=$((SECONDS + 300)) remaining
  while [ "$SECONDS" -lt "$deadline" ]; do
    remaining=$(oc get csv -A -o json 2>/dev/null \
      | jq -r '.items[] | select((.metadata.namespace | test("^(openshift-storage|openshift-operator-lifecycle-manager|cert-manager(-.*)?)$")) | not) | "\(.metadata.namespace)/\(.metadata.name)"' || true)
    [ -z "$remaining" ] && return 0
    sleep 10
  done
  echo "Timed out waiting for non-ODF CSVs to be removed: $remaining" >&2
  return 1
}

cleanup_stale_webhooks() {
  local res name svc_ns svc_name key
  local -A seen=()
  local -a res_list=(mutatingwebhookconfigurations validatingwebhookconfigurations)
  for res in "${res_list[@]}"; do
    while IFS=$'\t' read -r name svc_ns svc_name; do
      [ -n "$name" ] || continue
      key="$res/$name"
      [ -n "${seen[$key]:-}" ] && continue
      if printf '%s' "$name" | grep -qi 'cert-manager'; then
        continue
      fi
      if printf '%s' "$name" | grep -qiE 'tekton|odh|istio|maistra|kiali|authorino|knative|nvidia|gitops|argocd|devworkspace|jaeger' \
         || ! oc get service "$svc_name" -n "$svc_ns" >/dev/null 2>&1; then
        seen[$key]=1
        run oc delete "$res" "$name" --ignore-not-found
      fi
    done < <(oc get "$res" -o json 2>/dev/null \
      | jq -r '.items[] | .metadata.name as $n | (.webhooks // [])[]? | select(.clientConfig.service != null) | [$n, .clientConfig.service.namespace, .clientConfig.service.name] | @tsv' || true)
  done
}

cleanup_non_odf_console_plugins() {
  local cp
  while read -r cp; do
    [ -n "$cp" ] || continue
    case "$cp" in
      monitoring-plugin|networking-console-plugin|odf-console) continue ;;
    esac
    run oc delete consoleplugin.console.openshift.io "$cp" --ignore-not-found
  done < <(oc get consoleplugins.console.openshift.io -o jsonpath='{range .items[*]}{.metadata.name}{"\n"}{end}' 2>/dev/null || true)
}

wait_non_odf_crds_gone() {
  [ "$DRY_RUN" -eq 0 ] || return 0
  local -a crds=("$@")
  [ "${#crds[@]}" -gt 0 ] || return 0
  local deadline=$((SECONDS + 600)) pending crd res ns name
  while [ "$SECONDS" -lt "$deadline" ]; do
    pending=""
    for crd in "${crds[@]}"; do
      oc get crd "$crd" >/dev/null 2>&1 || continue
      pending+="$crd "
      res="${crd%%.*}.${crd#*.}"
      while IFS=$'\t' read -r ns name; do
        [ -n "$name" ] || continue
        if [ -n "$ns" ]; then
          oc patch "$res" "$name" -n "$ns" --type=merge -p '{"metadata":{"finalizers":null}}' >/dev/null 2>&1 || true
        else
          oc patch "$res" "$name" --type=merge -p '{"metadata":{"finalizers":null}}' >/dev/null 2>&1 || true
        fi
      done < <(oc get "$res" -A -o json 2>/dev/null \
        | jq -r '.items[]? | select((.metadata.finalizers // []) | length > 0) | [.metadata.namespace // "", .metadata.name] | @tsv' 2>/dev/null || true)
    done
    [ -z "${pending// /}" ] && return 0
    sleep 10
  done
  echo "Timed out waiting for CRDs to be removed: $pending" >&2
  return 1
}

wait_cleanup_namespaces_gone() {
  [ "$DRY_RUN" -eq 0 ] || return 0
  local -a namespaces=("$@")
  [ "${#namespaces[@]}" -gt 0 ] || return 0
  local start=$SECONDS deadline=$((SECONDS + 600)) pending ns forced=0
  while [ "$SECONDS" -lt "$deadline" ]; do
    pending=""
    for ns in "${namespaces[@]}"; do
      if oc get namespace "$ns" >/dev/null 2>&1; then
        pending+="$ns "
      fi
    done
    [ -z "${pending// /}" ] && return 0
    if [ "$forced" -eq 0 ] && [ $((SECONDS - start)) -ge 30 ]; then
      for ns in $pending; do
        oc delete pods --all -n "$ns" --force --grace-period=0 --ignore-not-found >/dev/null 2>&1 || true
      done
      forced=1
    fi
    sleep 10
  done
  echo "Timed out waiting for namespaces to be removed: $pending" >&2
  return 1
}

cleanup_non_odf_operators() {
  log 'Remove non-ODF operators, CRDs, and demo namespaces (keep openshift-storage and cert-manager)'
  if oc get crd applicationsets.argoproj.io >/dev/null 2>&1; then
    delete_cr_instances applicationsets.argoproj.io
  fi
  if oc get crd applications.argoproj.io >/dev/null 2>&1; then
    delete_cr_instances applications.argoproj.io
  fi

  local -a namespaces=()
  local -a crds=()
  mapfile -t namespaces < <(list_cleanup_namespaces)
  mapfile -t crds < <(list_non_odf_crds)

  local ns name
  while IFS=$'\t' read -r ns name; do
    [ -n "$name" ] || continue
    run oc delete subscription "$name" -n "$ns" --ignore-not-found --wait=false
  done < <(oc get subscription -A -o json 2>/dev/null \
    | jq -r '.items[] | select((.metadata.namespace | test("^(openshift-storage|cert-manager(-.*)?)$")) | not) | select(.spec.name != "openshift-cert-manager-operator") | [.metadata.namespace, .metadata.name] | @tsv' || true)

  while IFS=$'\t' read -r ns name; do
    [ -n "$name" ] || continue
    run oc delete csv "$name" -n "$ns" --ignore-not-found --wait=false
  done < <(oc get csv -A -o json 2>/dev/null \
    | jq -r '.items[] | select((.metadata.namespace | test("^(openshift-storage|openshift-operator-lifecycle-manager|cert-manager(-.*)?)$")) | not) | [.metadata.namespace, .metadata.name] | @tsv' || true)

  wait_non_odf_csvs_gone
  cleanup_stale_webhooks
  cleanup_non_odf_console_plugins

  local crd
  if [ "${#crds[@]}" -gt 0 ]; then
    for crd in "${crds[@]}"; do
      run oc delete crd "$crd" --ignore-not-found --wait=false
    done
    wait_non_odf_crds_gone "${crds[@]}"
  fi

  if [ "${#namespaces[@]}" -gt 0 ]; then
    for ns in "${namespaces[@]}"; do
      run oc delete namespace "$ns" --ignore-not-found --wait=false
    done
    wait_cleanup_namespaces_gone "${namespaces[@]}"
  fi
}

wait_worker_gpu_removed() {
  [ "$DRY_RUN" -eq 0 ] || return 0
  local deadline=$((SECONDS + 1800)) pending
  log 'Wait for worker-gpu machines and nodes to be removed'
  while [ "$SECONDS" -lt "$deadline" ]; do
    pending=$(oc get machines -n openshift-machine-api -o json 2>/dev/null \
      | jq -r '.items[] | select(.metadata.name | test("worker-gpu")) | .metadata.name' || true)
    if [ -z "$pending" ] && [ -z "$(oc get nodes -l node-role.kubernetes.io/worker-gpu -o name 2>/dev/null || true)" ]; then
      return 0
    fi
    printf 'worker-gpu still present: %s\n' "${pending:-node}"
    sleep 15
  done
  echo 'Timed out waiting for worker-gpu machines/nodes to be removed' >&2
  return 1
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
  local sub channel minor target pkg channels
  minor=$(version | cut -d. -f1-2)
  target="stable-$minor"
  for sub in odf-operator odf-dependencies; do
    oc get subscription "$sub" -n openshift-storage >/dev/null 2>&1 || continue
    channel=$(oc get subscription "$sub" -n openshift-storage -o jsonpath='{.spec.channel}')
    [ "$channel" = "$target" ] && continue
    pkg=$(oc get subscription "$sub" -n openshift-storage -o jsonpath='{.spec.name}')
    channels=$(oc get packagemanifests -n openshift-marketplace "$pkg" -o jsonpath='{range .status.channels[*]}{.name} {end}' 2>/dev/null || true)
    case " $channels " in
      *" $target "*) run oc patch subscription "$sub" -n openshift-storage --type=merge -p "{\"spec\":{\"channel\":\"$target\"}}" ;;
      *) echo "skip $sub: channel $target not present in catalog for $pkg" ;;
    esac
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
  local deadline=$((SECONDS + 1800))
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

# Clean the cluster down to ODF before upgrading.
scale_down_gpu_workers
cleanup_non_odf_operators
wait_worker_gpu_removed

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
  cur_minor=${current%.*}
  cur_minor=${cur_minor#*.}
  if [ "$cur_minor" -ge "${minor#*.}" ]; then
    echo "Already at or past ${minor} (${current}); skipping."
    continue
  fi
  upgrade_to_minor "$minor"
done

log 'Verification'
oc get clusterversion
oc get clusteroperator
oc get mcp
oc get nodes
