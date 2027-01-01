"""Check the FE-21 plan and intake contract on disposable loopback MySQL data."""

import secrets
import unittest
from datetime import date, timedelta
from uuid import uuid4

from smoke_live_organizers import ASSIGNMENTS, CATALOG, LocalApi


class LivePlanSmoke(LocalApi):
    def sign_in_as_new_user(self):
        self.token = None
        login = {"email": f"plan-{uuid4().hex}@example.test", "password": secrets.token_hex(16)}
        self.request("POST", "/api/auth/register", 200, login)
        self.token = self.request("POST", "/api/auth/login", 200, login)["accessToken"]

    def test_plan_and_reports(self):
        today = date.today()
        monday = today - timedelta(days=today.weekday())
        days = "MONDAY TUESDAY WEDNESDAY THURSDAY FRIDAY SATURDAY SUNDAY".split()
        suffix = uuid4().hex
        self.sign_in_as_new_user()
        model = self.request("POST", CATALOG, 201, {
            "name": "FE21 7x1", "productCode": suffix, "qrCode": "qr:" + suffix,
            "daysCovered": 7, "compartmentsPerDay": 1,
            "compartments": [{"dayOfWeek": day, "timeOfDay": "MORNING"} for day in days],
        })
        home, travel = [
            self.request("POST", ASSIGNMENTS, 201, {"organizerId": model["id"], "displayName": name})["id"]
            for name in ("Home", "Travel")
        ]
        for name in ("Alfa", "Beta"):
            med = self.request("POST", "/api/medications", 201, {
                "name": name, "form": "LIQUID", "startDate": str(today), "userOrganizerId": home,
                "doseAmount": 0.25, "doseUnit": "ML",
            })
            self.request("PATCH", f"/api/medications/{med['id']}/schedule", 200, {
                "validFrom": str(today), "days": [days[today.weekday()]],
                "times": [{"time": "08:00", "timeOfDay": "MORNING"}],
            })

        daily = f"/api/plan/daily?date={today}&userOrganizerId="
        week = f"/api/plan/weekly?weekStart={monday}&userOrganizerId={home}"
        history = f"/api/intake?from={today}&to={today}"
        self.assertEqual(self.request("GET", daily + str(travel), 200)["groups"], [])
        plan = self.request("GET", daily + str(home), 200)
        group, = plan["groups"]
        first, second = group["doses"]
        self.assertEqual(first["compartmentId"], second["compartmentId"])
        self.assertNotEqual(first["id"], second["id"])
        self.assertEqual(self.request("GET", history, 200), [])
        expected = {}
        for dose, status in ((first, "TAKEN"), (second, "SKIPPED")):
            path = f"/api/dose-occurrences/{dose['id']}"
            self.assertEqual(dose["userOrganizerId"], home)
            self.assertEqual(dose["doseAmount"], 0.25)
            self.assertEqual(self.request("GET", path, 200)["status"], "PENDING")
            saved = self.request("POST", path + "/intake", 201, {"status": status, "note": "FE21"})
            self.assertEqual(saved["doseOccurrenceId"], dose["id"])
            self.assertEqual(saved["status"], status)
            self.assertEqual(self.request("GET", path, 200)["status"], status)
            expected[dose["id"]] = status

        rows = self.request("GET", history, 200)
        self.assertEqual(len(rows), 2)
        self.assertEqual({row["doseOccurrenceId"]: row["status"] for row in rows}, expected)
        self.assertTrue(all(row["scheduledDate"] == str(today) and row["note"] == "FE21" for row in rows))
        week_days = self.request("GET", week, 200)["days"]
        self.assertEqual([row["date"] for row in week_days], [str(monday + timedelta(days=n)) for n in range(7)])
        doses = week_days[today.weekday()]["groups"][0]["doses"]
        self.assertEqual({row["id"]: row["status"] for row in doses}, expected)
        self.sign_in_as_new_user()
        self.assertEqual(self.request("GET", history, 200), [])


if __name__ == "__main__":
    unittest.main(verbosity=2)
