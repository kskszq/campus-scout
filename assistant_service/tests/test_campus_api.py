import json
import unittest

import httpx

from assistant_service.campus_api import CampusApi, CampusError


class CampusApiTests(unittest.IsolatedAsyncioTestCase):
    async def test_login_token_is_only_sent_to_spring(self):
        def spring(request):
            self.assertEqual(request.url.path, "/user/me")
            self.assertEqual(request.headers["Authorization"], "session-token")
            return httpx.Response(200, json={"success": True, "data": {"id": 42}})

        async with httpx.AsyncClient(base_url="http://campus", transport=httpx.MockTransport(spring)) as client:
            self.assertEqual(await CampusApi(client, "session-token").user_id(), 42)

    async def test_rejects_expired_login(self):
        def spring(_request):
            return httpx.Response(401)

        async with httpx.AsyncClient(base_url="http://campus", transport=httpx.MockTransport(spring)) as client:
            with self.assertRaises(CampusError) as error:
                await CampusApi(client, "expired").user_id()
            self.assertEqual(error.exception.status, 401)

    async def test_confirmation_reuses_id_and_sends_no_claimed_user_id(self):
        request_id = "9b4e87d8-e6ff-4fa6-9c13-4f97440e1b6c"
        visit_at = "2027-01-02T18:00:00"
        seen = []

        def spring(request):
            self.assertEqual(request.method, "POST")
            self.assertEqual(request.url.path, "/customer-assistant/appointments")
            seen.append(json.loads(request.content))
            return httpx.Response(200, json={"success": True, "data": {"id": 7}})

        async with httpx.AsyncClient(base_url="http://campus", transport=httpx.MockTransport(spring)) as client:
            api = CampusApi(client, "session-token")
            for _ in range(2):
                self.assertEqual(await api.create_appointment(request_id, 2, visit_at), {"id": 7})

        self.assertEqual(seen, [{"requestId": request_id, "shopId": 2, "visitAt": visit_at}] * 2)
