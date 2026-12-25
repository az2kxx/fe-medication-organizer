"""Run the FE-21 organizer contract against a disposable local backend."""

import json
import secrets
import unittest
from http.client import HTTPConnection
from urllib.parse import urlencode
from uuid import uuid4


CATALOG = "/api/organizers"
ASSIGNMENTS = "/api/user-organizers"
MINE = ASSIGNMENTS + "/me"


class LocalApi(unittest.TestCase):
    token = None

    def request(self, method, path, status, payload=None):
        headers = {"Accept": "application/json"}
        if self.token:
            headers["Authorization"] = "Bearer " + self.token
        if payload is not None:
            headers["Content-Type"] = "application/json"

        connection = HTTPConnection("127.0.0.1", 8080, timeout=10)
        try:
            body = None if payload is None else json.dumps(payload)
            connection.request(method, path, body=body, headers=headers)
            response = connection.getresponse()
            self.assertEqual(response.status, status, f"{method} {path}")
            result = response.read()
        finally:
            connection.close()

        if status == 204:
            self.assertEqual(result, b"", f"{method} {path}")
        elif status < 300:
            return json.loads(result)

    def assert_id(self, value):
        self.assertIs(type(value), int)
        self.assertGreater(value, 0)


class LiveOrganizerSmoke(LocalApi):
    def test_catalog_and_own_assignments(self):
        self.request("GET", CATALOG, 401)
        self.request("GET", MINE, 401)

        suffix = uuid4().hex
        login = {"email": f"fe21-{suffix}@example.test", "password": secrets.token_urlsafe(16)}
        user = self.request("POST", "/api/auth/register", 200, {**login, "displayName": "FE21 smoke"})
        self.assert_id(user["id"])
        self.token = self.request("POST", "/api/auth/login", 200, login)["accessToken"]
        self.assertTrue(isinstance(self.token, str) and self.token, "Login returned no access token")
        self.assertEqual(self.request("GET", MINE, 200), [])

        layout = [
            {"dayOfWeek": "MONDAY", "timeOfDay": "MORNING"},
            {"dayOfWeek": "MONDAY", "timeOfDay": "EVENING"},
        ]
        fields = {
            "productCode": f"fe21-{suffix}",
            "qrCode": f"qr:fe21/{suffix}?v=1&size=2",
            "name": f"FE21 {suffix}",
            "daysCovered": 1,
            "compartmentsPerDay": 2,
        }
        model = {**fields, "compartments": layout}
        created = self.request("POST", CATALOG, 201, model)
        model_id = created["id"]
        self.assert_id(model_id)
        self.request("POST", CATALOG, 409, model)

        def check_model(record):
            self.assertIsInstance(record, dict)
            self.assertEqual(record["id"], model_id)
            self.assertIs(record["active"], True)
            self.assertEqual({key: record[key] for key in fields}, fields)
            slots = sorted(record["compartments"], key=lambda slot: slot["positionIndex"])
            self.assertEqual(len(slots), len(layout))
            for index, (slot, expected) in enumerate(zip(slots, layout)):
                self.assert_id(slot["id"])
                self.assertEqual(slot["positionIndex"], index)
                self.assertEqual({key: slot[key] for key in expected}, expected)
            self.assertEqual(len({slot["id"] for slot in slots}), len(layout))
            return [slot["id"] for slot in slots]

        compartment_ids = check_model(created)
        catalog = self.request("GET", CATALOG, 200)
        self.assertIsInstance(catalog, list)
        matches = [entry for entry in catalog if entry["id"] == model_id]
        self.assertEqual(len(matches), 1)
        self.assertEqual(check_model(matches[0]), compartment_ids)
        for key in ("productCode", "qrCode"):
            with self.subTest(lookup=key):
                match = self.request("GET", CATALOG + "?" + urlencode({key: fields[key]}), 200)
                self.assertEqual(check_model(match), compartment_ids)
                self.request("GET", CATALOG + "?" + urlencode({key: f"missing-{suffix}"}), 404)

        self.request("POST", ASSIGNMENTS, 400, {"organizerId": 0})
        names = {}
        for name in ("Home", "Travel"):
            payload = {"organizerId": model_id, "displayName": name}
            assignment = self.request("POST", ASSIGNMENTS, 201, payload)
            assignment_id = assignment["id"]
            self.assert_id(assignment_id)
            self.assertNotIn(assignment_id, names)
            self.assertEqual(assignment["organizerId"], model_id)
            self.assertEqual(assignment["userId"], user["id"])
            self.assertEqual(assignment["displayName"], name)
            self.assertIs(assignment["active"], True)
            self.assertIs(assignment["isDefault"], False)
            names[assignment_id] = name

        def check_mine(default_id):
            rows = self.request("GET", MINE, 200)
            self.assertIsInstance(rows, list)
            self.assertCountEqual([row["id"] for row in rows], names.keys())
            for row in rows:
                self.assertEqual(row["userId"], user["id"])
                self.assertEqual(row["displayName"], names[row["id"]])
                self.assertIs(row["active"], True)
                self.assertIs(row["isDefault"], row["id"] == default_id)
                self.assertEqual(row["organizerId"], model_id)
            return rows

        rows = check_mine(default_id=None)
        # A model and an assignment have independent IDs. With two assignments
        # of one model, at least one ID differs even in an empty database.
        distinct = next(row for row in rows if row["id"] != row["organizerId"])
        assigned_model = self.request("GET", f"{CATALOG}/{distinct['organizerId']}", 200)
        self.assertEqual(check_model(assigned_model), compartment_ids)
        home_id, travel_id = names
        for assignment_id in (home_id, travel_id):
            self.request("PATCH", f"{MINE}/{assignment_id}/default", 204)
            check_mine(default_id=assignment_id)
        self.request("DELETE", f"{MINE}/{travel_id}/default", 204)
        check_mine(default_id=None)


if __name__ == "__main__":
    unittest.main(verbosity=2)
