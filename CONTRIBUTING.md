# Contributing

Thanks for contributing to AI Test Plugin.

## Development Notes

- Use JDK 17 for core compilation and self-checks.
- Use JDK 21 for IntelliJ plugin packaging.
- Keep source changes under `com.aitest.plugin.*`.
- Do not commit generated output from `build/` or `out/`.

## Before Opening A Pull Request

Run the current regression check:

```bash
mkdir -p out
find ai-test-core/src/main/java -name "*.java" | xargs javac -d out
java -cp out com.aitest.plugin.core.SelfTest
```

If you changed the IntelliJ plugin packaging flow, also verify:

```bash
zsh scripts/build-idea-plugin.sh
```

## Pull Request Expectations

- Keep changes focused.
- Describe user-visible behavior changes clearly.
- Note any JDK or IntelliJ version assumptions.
- Include screenshots when UI behavior changes inside IntelliJ IDEA.

## Security

- Never commit real database credentials.
- Prefer readonly accounts for JDBC schema inspection.
