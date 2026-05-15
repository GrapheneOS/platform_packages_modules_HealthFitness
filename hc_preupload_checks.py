#!/usr/bin/env python3
# Copyright (C) 2026 The Android Open Source Project
#
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#      http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.

import subprocess
import sys
import re

# Define banned patterns and their descriptions
# Format: (regex_pattern, error_message, file_extension_regex)
BANNED_PATTERNS = [
    (
        r'new TemporaryFolder\s*\(\s*\)',
        "Found direct usage of 'new TemporaryFolder()'. "
        "Please use 'PersistentTemporaryFolder' (annotated with @Rule) instead to avoid issues on low storage. "
        "PersistentTemporaryFolder ensures files are stored in the persistent files directory.",
        r'\.java$'
    ),
]

def get_staged_files():
    """Returns a list of staged files (Added or Modified)."""
    try:
        output = subprocess.check_output(
            ['git', 'diff', '--cached', '--name-only', '--diff-filter=AM'],
            encoding='utf-8'
        )
        return output.splitlines()
    except subprocess.CalledProcessError:
        return []

def get_added_lines(file_path):
    """Returns the added lines (starting with '+') from a staged file's diff."""
    try:
        output = subprocess.check_output(
            ['git', 'diff', '--cached', '-U0', file_path],
            encoding='utf-8'
        )
        # Skip the diff header lines
        lines = output.splitlines()
        return [line[1:] for line in lines if line.startswith('+') and not line.startswith('+++')]
    except subprocess.CalledProcessError:
        return []

def main():
    found_bad_usage = False
    staged_files = get_staged_files()

    for file_path in staged_files:
        relevant_patterns = [
            (p, msg) for p, msg, ext in BANNED_PATTERNS
            if re.search(ext, file_path)
        ]

        if not relevant_patterns:
            continue

        added_lines = get_added_lines(file_path)
        for line in added_lines:
            for pattern, message in relevant_patterns:
                if re.search(pattern, line):
                    print(f"ERROR: {file_path}: Banned pattern found: '{pattern}'")
                    print(f"  Line: {line.strip()}")
                    print(f"  Suggestion: {message}")
                    print("-" * 40)
                    found_bad_usage = True

    if found_bad_usage:
        sys.exit(1)

if __name__ == "__main__":
    main()
