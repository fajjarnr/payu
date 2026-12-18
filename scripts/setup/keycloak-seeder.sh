#!/bin/bash
# Creates test users in Keycloak realm

set -e

KEYCLOAK_URL="${KEYCLOAK_URL:-http://localhost:8099}"
ADMIN_USER="${KEYCLOAK_ADMIN_USERNAME:-admin}"
ADMIN_PASS="${KEYCLOAK_ADMIN_PASSWORD:?set KEYCLOAK_ADMIN_PASSWORD from approved secret}"
REALM="${KEYCLOAK_REALM:-payu}"
CUSTOMER_PASSWORD="${KEYCLOAK_CUSTOMER_PASSWORD:?set KEYCLOAK_CUSTOMER_PASSWORD from approved secret}"
ADMIN_USER_PASSWORD="${KEYCLOAK_ADMIN_USER_PASSWORD:?set KEYCLOAK_ADMIN_USER_PASSWORD from approved secret}"

echo "=========================================="
echo "PayU Keycloak User Seeder"
echo "=========================================="

echo "Getting admin access token..."
ADMIN_TOKEN=$(curl -s -X POST "${KEYCLOAK_URL}/realms/master/protocol/openid-connect/token" \
  -H "Content-Type: application/x-www-form-urlencoded" \
  -d "username=${ADMIN_USER}" \
  -d "password=${ADMIN_PASS}" \
  -d "grant_type=password" \
  -d "client_id=admin-cli" | grep -o '"access_token":"[^"]*"' | cut -d'"' -f4)

if [ -z "$ADMIN_TOKEN" ]; then
    echo "ERROR: Failed to get admin token"
    exit 1
fi

echo "✓ Admin token obtained"

create_user() {
    local username=$1
    local email=$2
    local firstname=$3
    local lastname=$4
    local password=$5

    echo ""
    echo "Creating user: $username"

    USER_ID=$(curl -s -X GET "${KEYCLOAK_URL}/admin/realms/${REALM}/users?username=${username}" \
      -H "Authorization: Bearer ${ADMIN_TOKEN}" \
      -H "Content-Type: application/json" | grep -o '"id":"[^"]*"' | head -1 | cut -d'"' -f4)

    if [ -n "$USER_ID" ]; then
        echo "  User $username already exists (ID: $USER_ID)"
        curl -s -X PUT "${KEYCLOAK_URL}/admin/realms/${REALM}/users/${USER_ID}/reset-password" \
          -H "Authorization: Bearer ${ADMIN_TOKEN}" \
          -H "Content-Type: application/json" \
          -d "{\"type\":\"password\",\"value\":\"${password}\",\"temporary\":false}"
        echo "  ✓ Password updated"
        return
    fi

    USER_ID=$(curl -s -X POST "${KEYCLOAK_URL}/admin/realms/${REALM}/users" \
      -H "Authorization: Bearer ${ADMIN_TOKEN}" \
      -H "Content-Type: application/json" \
      -d "{\"username\":\"${username}\",\"email\":\"${email}\",\"firstName\":\"${firstname}\",\"lastName\":\"${lastname}\",\"enabled\":true,\"emailVerified\":true}" | grep -o '"id":"[^"]*"' | cut -d'"' -f4)

    if [ -z "$USER_ID" ]; then
        # Get user ID after creation
        USER_ID=$(curl -s -X GET "${KEYCLOAK_URL}/admin/realms/${REALM}/users?username=${username}" \
          -H "Authorization: Bearer ${ADMIN_TOKEN}" \
          -H "Content-Type: application/json" | grep -o '"id":"[^"]*"' | head -1 | cut -d'"' -f4)
    fi

    if [ -n "$USER_ID" ]; then
        curl -s -X PUT "${KEYCLOAK_URL}/admin/realms/${REALM}/users/${USER_ID}/reset-password" \
          -H "Authorization: Bearer ${ADMIN_TOKEN}" \
          -H "Content-Type: application/json" \
          -d "{\"type\":\"password\",\"value\":\"${password}\",\"temporary\":false}"

        echo "  ✓ User created with password"
    else
        echo "  ✗ Failed to create user"
    fi
}

create_user "customer1" "customer1@payu.fajjjar.my.id" "Customer" "One" "$CUSTOMER_PASSWORD"
create_user "customer2" "customer2@payu.fajjjar.my.id" "Customer" "Two" "$CUSTOMER_PASSWORD"
create_user "admin" "admin@payu.fajjjar.my.id" "System" "Administrator" "$ADMIN_USER_PASSWORD"

echo ""
echo "=========================================="
echo "Test Users Created Successfully!"
echo "=========================================="
echo ""
echo "Users: customer1, customer2, admin (passwords from env, not printed)"
echo "=========================================="
