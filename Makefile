# Homebrew does not put Java 17 on the path.
JAVA_HOME ?= $(shell brew --prefix openjdk@17)/libexec/openjdk.jdk/Contents/Home
export JAVA_HOME

.PHONY: test verify no-other-test-run

# Every gate that needs no Docker.
test:
	tools/check-by-hand.sh
	./gradlew ktlintCheck test koverVerify

# The gate of a slice. S06 adds the integration tests.
verify: no-other-test-run test

# Two test runs do not fit into the memory of the Mac mini.
no-other-test-run:
	@if [ -n "$$(docker ps --quiet --filter label=org.testcontainers=true 2>/dev/null)" ]; then \
		echo "Another test run has containers open. Start make verify again when it is done." >&2; exit 1; \
	fi
