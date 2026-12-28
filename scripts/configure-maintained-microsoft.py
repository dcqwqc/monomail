#!/usr/bin/env python3
import argparse
import json
import pathlib
import uuid

PACKAGE = "de.qwqc.monomail"
SIGNATURE = "Eo4E95sGFuu/G0AhnJL/A4B/DEs="
REDIRECT = "msauth://de.qwqc.monomail/Eo4E95sGFuu%2FG0AhnJL%2FA4B%2FDEs%3D"

def configuration(client_id):
    client = uuid.UUID(client_id)
    if not client.int or str(client) != client_id.lower():
        raise ValueError("A nonzero canonical Microsoft Application (client) ID is required.")
    return {
        "client_id": str(client),
        "authorization_user_agent": "BROWSER",
        "redirect_uri": REDIRECT,
        "account_mode": "MULTIPLE",
        "broker_redirect_uri_registered": False,
        "authorities": [{"type": "AAD", "audience": {"type": "PersonalMicrosoftAccount"}}]
    }

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("client_id", nargs="?")
    parser.add_argument("--registration-info", action="store_true")
    args = parser.parse_args()
    if args.registration_info:
        print(json.dumps({"name": "Monomail", "package": PACKAGE, "signature_hash": SIGNATURE, "redirect_uri": REDIRECT, "account_type": "PersonalMicrosoftAccount", "delegated_permissions": ["User.Read", "Mail.Read", "Mail.ReadWrite", "Mail.Send"]}, indent=2))
        return
    if not args.client_id:
        parser.error("Provide the Microsoft Application (client) ID from your own registered app.")
    try:
        config = configuration(args.client_id)
    except ValueError as exc:
        parser.error(str(exc))
    root = pathlib.Path(__file__).resolve().parents[1]
    target = root / "app/src/githubRelease/res/raw/maintained_msal_config.json"
    target.parent.mkdir(parents=True, exist_ok=True)
    tmp = target.with_suffix(".tmp")
    tmp.write_text(json.dumps(config, indent=2) + "\n")
    tmp.replace(target)
    print("Maintained Microsoft OAuth configuration written. Registration and consent must be verified by Microsoft.")

if __name__ == "__main__":
    main()
