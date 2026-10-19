#!/usr/bin/env python3
"""Local API acceptance tests. Creates and removes only this run's QA trips.

Uses seeded demo accounts, independent cookie jars, no email endpoints, and no AI calls.
Run against the freshly built local app: python3 scripts/smoke_scenarios.py
"""
from __future__ import annotations

import argparse
import datetime as dt
from decimal import Decimal
from http.cookiejar import CookieJar
import json
from pathlib import Path
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid
from zoneinfo import ZoneInfo


class Client:
    def __init__(self, base_url):
        self.base_url = base_url
        self.opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(CookieJar()))

    def request(self, method, path, body=None, expected=200):
        encoded = json.dumps(body).encode() if body is not None else None
        request = urllib.request.Request(self.base_url + path, data=encoded, method=method,
                                         headers={"Content-Type": "application/json", "Accept": "application/json, text/calendar"})
        try:
            response = self.opener.open(request, timeout=30)
        except urllib.error.HTTPError as error:
            response = error
        with response:
            status, content_type, raw = response.status, response.headers.get("Content-Type", ""), response.read()
        text = raw.decode("utf-8")
        payload = json.loads(text, parse_float=Decimal) if "json" in content_type and text else text
        if status != expected:
            message = payload.get("error", payload.get("message", "")) if isinstance(payload, dict) else text[:100]
            raise AssertionError(f"{method} {path}: expected HTTP {expected}, received {status}: {message}")
        return payload


def check(condition, message):
    if not condition:
        raise AssertionError(message)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base-url", default="http://localhost:8080")
    parser.add_argument("--output", type=Path, default=Path(__file__).resolve().parents[1] / "output/report/api-results.json")
    args = parser.parse_args()
    parsed = urllib.parse.urlparse(args.base_url)
    if parsed.scheme != "http" or parsed.hostname not in {"localhost", "127.0.0.1", "::1"}:
        parser.error("These acceptance tests only run against a local HTTP server.")
    base_url = args.base_url.rstrip("/")
    started = dt.datetime.now(ZoneInfo("Australia/Sydney"))
    clock = time.monotonic()
    marker = "QA verification " + started.strftime("%Y%m%d-%H%M%S") + "-" + uuid.uuid4().hex[:6]
    owner, editor, viewer, anonymous = [Client(base_url) for _ in range(4)]
    rows, created_ids, context = [], [], {}

    def scenario(name, action, required=False):
        tick = time.monotonic()
        try:
            evidence = action()
            rows.append({"scenario": name, "status": "passed", "elapsed_ms": round((time.monotonic() - tick) * 1000), "evidence": evidence})
            print("PASS", name)
            return evidence
        except Exception as error:
            rows.append({"scenario": name, "status": "failed", "elapsed_ms": round((time.monotonic() - tick) * 1000), "error": str(error)})
            print("FAIL", name, str(error), file=sys.stderr)
            if required:
                raise
            return None

    def login():
        for label, client, email in (("owner", owner, "abdul@example.com"), ("editor", editor, "sam@example.com"), ("viewer", viewer, "maya@example.com")):
            user = client.request("POST", "/api/auth/login", {"email": email, "password": "Demo1234"})
            context[label] = user["id"]
        check(len({context[role] for role in ("owner", "editor", "viewer")}) == 3, "Expected three distinct demo users")
        return {"independent_sessions": 3, "user_ids": {role: context[role] for role in ("owner", "editor", "viewer")}}

    def catalog():
        library = owner.request("GET", "/api/destinations")
        count = {"countries": len(library["countries"]), "cities": len(library["cities"]), "attractions": sum(len(city["attractions"]) for city in library["cities"])}
        check(count == {"countries": 32, "cities": 65, "attractions": 130}, f"Unexpected catalog totals: {count}")
        photos = [entry["photo"] for city in library["cities"] for entry in [city, *city["attractions"]]]
        check(all(all(photo.get(field) for field in ("url", "sourceUrl", "credit", "license", "caption")) for photo in photos), "Missing photo attribution")
        check(all(photo["url"].startswith("https://") for photo in photos), "Catalog photo must be a remote HTTPS photograph")
        context["sydney"] = next(city for city in library["cities"] if city["id"] == "sydney")
        context["tokyo"] = next(city for city in library["cities"] if city["id"] == "tokyo")
        return {**count, "attributed_photo_entries": len(photos)}

    def create_trip(custom=False):
        body = {"destination": "QA Hidden Valley " + marker[-6:] if custom else "Sydney", "country": "Custom Country" if custom else "Australia",
                "startDate": "2030-10-01", "endDate": "2030-10-03", "dates": "1–3 October 2030", "budget": "A$2,000 pp", "people": 3}
        if not custom:
            body["destinationId"] = "sydney"
        trip = owner.request("POST", "/api/trips", body)
        created_ids.append(trip["id"])
        owner.request("PUT", f"/api/trips/{trip['id']}", {"title": marker + (" custom" if custom else " Sydney")})
        if custom:
            check(trip["imageUrl"] == "/images/custom-destination.svg", "A custom location must use the neutral cover")
            check(not trip.get("coverSourceUrl"), "Custom cover must not claim a real-photo source")
        else:
            context["trip_id"] = trip["id"]
            check(trip["imageUrl"] == context["sydney"]["photo"]["url"], "Sydney must use its own catalog photo")
            check(trip.get("coverSourceUrl") == context["sydney"]["photo"]["sourceUrl"], "Real cover must preserve attribution")
        return {"trip_id": trip["id"], "city": trip["city"], "cover": "neutral custom cover" if custom else "real Sydney photo with attribution"}

    def trip_path(suffix=""):
        return f"/api/trips/{context['trip_id']}" + suffix

    def itinerary():
        return owner.request("GET", trip_path())["itinerary"]

    def pack(ids=None, day=1, start="09:00", city="sydney"):
        return {"cityId": city, "attractionIds": ids if ids is not None else [a["id"] for a in context["sydney"]["attractions"]], "dayNumber": day, "startTime": start}

    def nonmember():
        editor.request("GET", trip_path(), expected=403)
        editor.request("GET", trip_path("/calendar"), expected=403)
        return {"trip": 403, "calendar": 403}

    def invite_members():
        for client, email, role in ((editor, "sam@example.com", "EDITOR"), (viewer, "maya@example.com", "VIEWER")):
            invitation = owner.request("POST", trip_path("/invite"), {"email": email, "role": role})
            if role == "EDITOR":
                viewer.request("POST", f"/api/trips/invitations/{invitation['id']}/accept", {}, expected=403)
            client.request("POST", f"/api/trips/invitations/{invitation['id']}/accept", {})
        detail = owner.request("GET", trip_path())
        roles = {member["userId"]: member["role"] for member in detail["members"]}
        check(roles == {context["owner"]: "OWNER", context["editor"]: "EDITOR", context["viewer"]: "VIEWER"}, "Expected owner/editor/viewer membership")
        return {"roles": roles, "wrong_recipient_accept": 403, "delivery": "local invitations only; no email endpoint called"}

    def permissions():
        viewer.request("GET", trip_path())
        viewer.request("POST", trip_path("/starter-pack"), pack(), expected=403)
        viewer.request("POST", trip_path("/expenses"), {"amount": "10", "paidById": context["viewer"], "currency": "AUD", "category": "Food"}, expected=403)
        editor.request("PUT", trip_path(), {"title": "This must not replace the QA trip title"}, expected=403)
        return {"viewer_read": 200, "viewer_add_places": 403, "viewer_add_expense": 403, "editor_change_owner_details": 403}

    def invalid_pack_atomic():
        before = len(itinerary())
        first = context["sydney"]["attractions"][0]["id"]
        owner.request("POST", trip_path("/starter-pack"), pack([first, "not-a-real-attraction"]), expected=400)
        check(len(itinerary()) == before, "An invalid pack must insert no partial activities")
        return {"invalid_attraction_http": 400, "activities_before": before, "activities_after": len(itinerary())}

    def invalid_pack_boundaries():
        before = len(itinerary())
        cases = [pack(day=4), pack(start="23:59"), pack([context["tokyo"]["attractions"][0]["id"]], city="tokyo")]
        for body in cases:
            owner.request("POST", trip_path("/starter-pack"), body, expected=400)
        check(len(itinerary()) == before, "Date/time/location validation must not add stops")
        return {"out_of_trip_day": 400, "overnight_overflow": 400, "unrelated_city": 400, "added": 0}

    def valid_pack():
        result = editor.request("POST", trip_path("/starter-pack"), pack())
        check(result["added"] == 2 and result["skipped"] == 0, "Editor must add two Sydney attractions")
        stops = itinerary()
        check(len(stops) == 2, "Two itinerary activities expected")
        check(all(stop.get("imageUrl") and stop.get("latitude") is not None and stop.get("longitude") is not None for stop in stops), "Activities need photos and map coordinates")
        context["stop_id"] = stops[0]["id"]
        return {"added": result["added"], "stops": [{"name": stop["name"], "time": stop["time"], "endTime": stop["endTime"], "day": stop["dayNumber"]} for stop in stops]}

    def duplicate_pack():
        result = editor.request("POST", trip_path("/starter-pack"), pack())
        check(result["added"] == 0 and result["skipped"] == 2 and len(itinerary()) == 2, "Retry must skip existing places")
        return {"added": result["added"], "skipped": result["skipped"], "activities_total": len(itinerary())}

    def viewer_edit():
        viewer.request("PUT", f"/api/trips/itinerary/{context['stop_id']}", {"name": "This must not be saved"}, expected=403)
        return {"edit_existing_activity": 403}

    def calendar():
        ics = viewer.request("GET", trip_path("/calendar"))
        check(ics.startswith("BEGIN:VCALENDAR\r\n") and ics.endswith("END:VCALENDAR\r\n"), "Expected RFC5545 calendar boundaries/CRLF")
        check(ics.count("BEGIN:VEVENT") == 2, "Calendar must include both added attractions")
        check("DTSTART:20301001T090000" in ics, "Calendar must preserve the selected trip date/time")
        check(all(len(line.encode()) <= 75 for line in ics.split("\r\n")), "Calendar content lines must be folded at 75 bytes")
        return {"events": 2, "first_start": "2030-10-01 09:00 local", "utf8_line_folding": "valid", "viewer_export": 200}

    def add_expense():
        initial = owner.request("GET", trip_path("/expenses"))
        check(initial.get("currency") == "AUD", "Ledger currency should come from trip budget")
        owner.request("POST", trip_path("/expenses"), {"paidById": context["owner"], "amount": "100", "currency": "AUD", "category": "Food", "description": "QA verification shared dinner"})
        ledger = owner.request("GET", trip_path("/expenses"))
        shares = {row["userId"]: Decimal(str(row["share"])) for row in ledger["balances"]}
        ordered = [shares[user_id] for user_id in sorted(shares)]
        check(ordered == [Decimal("33.34"), Decimal("33.33"), Decimal("33.33")], f"Incorrect cent distribution: {ordered}")
        check(sum(shares.values()) == Decimal("100"), "Shares must preserve every cent")
        check(sum(Decimal(str(row["net"])) for row in ledger["balances"]) == 0, "Balances must sum to zero")
        context["before_settlement"] = ledger
        return {"amount": "100.00 AUD", "shares_by_member_id": {str(key): str(value) for key, value in shares.items()}, "sum_of_shares": "100.00", "net_sum": "0.00"}

    def invalid_expenses():
        base = {"paidById": context["owner"], "amount": "10", "currency": "AUD", "category": "Food"}
        cases = {"mixed_currency": {"currency": "USD"}, "negative_amount": {"amount": "-1"}, "fraction_of_cent": {"amount": "0.001"},
                 "nonmember_payer": {"paidById": 99999999}, "unknown_split_member": {"splitAmong": [context["owner"], 99999999]}, "empty_split": {"splitAmong": []},
                 "payment_to_self": {"category": "SETTLEMENT", "splitAmong": [context["owner"]]}}
        for changes in cases.values():
            owner.request("POST", trip_path("/expenses"), {**base, **changes}, expected=400)
        ledger = owner.request("GET", trip_path("/expenses"))
        check(len(ledger["expenses"]) == 1 and Decimal(str(ledger["total"])) == 100, "Rejected expenses must not change the ledger")
        return {**{name: 400 for name in cases}, "persisted_expenses": 1, "total": "100.00 AUD"}

    def settlement():
        before = context["before_settlement"]
        debtor = next(row for row in before["balances"] if row["userId"] == context["editor"])
        amount = -Decimal(str(debtor["net"]))
        editor.request("POST", trip_path("/expenses"), {"paidById": context["editor"], "amount": str(amount), "currency": "AUD", "category": "SETTLEMENT", "description": "QA repayment", "splitAmong": [context["owner"]]})
        ledger = owner.request("GET", trip_path("/expenses"))
        check(Decimal(str(ledger["total"])) == Decimal("100"), "Repayment must not increase trip spending")
        check(set(ledger["categoryTotals"]) == {"Food"}, "Repayment must not appear as a spending category")
        check(next(row for row in ledger["balances"] if row["userId"] == context["editor"])["net"] == 0, "Repaying member should now be settled")
        check(sum(Decimal(str(row["net"])) for row in ledger["balances"]) == 0, "Settled balances must still sum to zero")
        check(len(ledger["expenses"]) == 2, "Payment remains in the audit history")
        return {"repayment": str(amount) + " AUD", "spending_before": "100.00", "spending_after": "100.00", "debtor_net_after": "0.00", "audit_rows": 2}

    def write_report():
        report = {"run_id": marker, "started_at": started.isoformat(), "timezone": "Australia/Sydney", "base_url": base_url,
                  "duration_seconds": round(time.monotonic() - clock, 2), "passed": sum(row["status"] == "passed" for row in rows),
                  "failed": sum(row["status"] == "failed" for row in rows), "created_trip_ids": created_ids,
                  "scope": "Local seeded demo sessions; only this run's QA trips mutated; no email or AI endpoints called", "scenarios": rows}
        args.output.parent.mkdir(parents=True, exist_ok=True)
        args.output.write_text(json.dumps(report, ensure_ascii=False, indent=2, default=str) + "\n", encoding="utf-8")

    try:
        scenario("Unauthenticated API access is denied", lambda: {"status": 401, "response": anonymous.request("GET", "/api/trips", expected=401)}, required=True)
        scenario("Three independent demo logins", login, required=True)
        scenario("Destination catalog and complete photo attribution", catalog, required=True)
        scenario("Create a trip with its real destination cover", create_trip, required=True)
        scenario("Create a custom place with a neutral cover", lambda: create_trip(custom=True))
        scenario("Nonmember cannot read trip or calendar", nonmember)
        scenario("Local invitation acceptance and role assignment", invite_members, required=True)
        scenario("Viewer reads but cannot write; owner settings protected", permissions)
        scenario("Invalid starter pack is atomic", invalid_pack_atomic)
        scenario("Starter pack validates dates, time, and destination", invalid_pack_boundaries)
        scenario("Editor adds two reviewed real-world attractions", valid_pack, required=True)
        scenario("Starter pack retry skips duplicates", duplicate_pack)
        scenario("Viewer cannot edit an existing itinerary event", viewer_edit)
        scenario("Calendar exports exact dates and valid ICS", calendar)
        scenario("100 AUD split three ways preserves every cent", add_expense, required=True)
        scenario("Invalid expense boundaries leave ledger unchanged", invalid_expenses)
        scenario("Repayment settles debt without inflating travel spend", settlement)
    except Exception:
        pass  # The failing required scenario is already captured with its exact error.
    finally:
        write_report()
        for trip_id in reversed(created_ids):
            # IDs are captured only from successful POST /api/trips responses in this process.
            def cleanup(owned_id=trip_id):
                owner.request("DELETE", f"/api/trips/{owned_id}")
                return {"deleted_only_this_runs_trip_id": owned_id}
            scenario(f"Clean up isolated QA trip {trip_id}", cleanup)
        write_report()
    failed = sum(row["status"] == "failed" for row in rows)
    print(f"{len(rows) - failed} passed, {failed} failed. Evidence: {args.output}")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
