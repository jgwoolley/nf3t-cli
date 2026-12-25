package com.yelloowstone.nf2t.cli;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.apache.nifi.util.FlowFilePackagerV3;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yelloowstone.nf2t.maven.MavenCoordinate;

import picocli.CommandLine;

/**
 * Tests exit codes, file contents, and command line options, including for invalid input.
 */
public class CliRegressionTest {

	@Rule
	public TemporaryFolder folder = new TemporaryFolder();

	private final ObjectMapper mapper = new ObjectMapper();
	private Path in;
	private Path out;

	private static class Execution {
		private int exitCode;
		private String stdout;
		private String stderr;
	}

	@Before
	public void setup() throws IOException {
		in = folder.newFolder("in").toPath();
		out = folder.newFolder("out").toPath();
	}

	private static Execution execute(final Object... args) {
		final StringWriter stdout = new StringWriter();
		final StringWriter stderr = new StringWriter();
		final CommandLine cmd = new CommandLine(new App());
		cmd.setOut(new PrintWriter(stdout, true));
		cmd.setErr(new PrintWriter(stderr, true));

		final Execution execution = new Execution();
		execution.exitCode = cmd.execute(Arrays.stream(args).map(Object::toString).toArray(String[]::new));
		execution.stdout = stdout.toString();
		execution.stderr = stderr.toString();
		return execution;
	}

	private JsonNode json(final Execution execution) throws IOException {
		return mapper.readTree(execution.stdout);
	}

	private static Execution unpackage(final Path in, final Path out, final Object... args) {
		return execute(Stream.concat(Stream.of("flowfiles", "unpackage", "--in", in, "--out", out), Arrays.stream(args))
				.toArray());
	}

	private static Execution packageFiles(final Path in, final Path out, final Object... args) {
		return execute(Stream.concat(Stream.of("flowfiles", "package", "--in", in, "--out", out), Arrays.stream(args))
				.toArray());
	}

	/** Writes a stream, given alternating filename attributes and contents. */
	private void writeStream(final String name, final String... filenamesAndContents) throws IOException {
		try (OutputStream os = Files.newOutputStream(in.resolve(name))) {
			for (int index = 0; index < filenamesAndContents.length; index += 2) {
				final byte[] content = filenamesAndContents[index + 1].getBytes(StandardCharsets.UTF_8);
				new FlowFilePackagerV3().packageFlowFile(new ByteArrayInputStream(content), os,
						Collections.singletonMap("filename", filenamesAndContents[index]), content.length);
			}
		}
	}

	private static List<String> list(final Path path) throws IOException {
		try (Stream<Path> paths = Files.list(path)) {
			return paths.map(x -> x.getFileName().toString()).sorted().collect(Collectors.toList());
		}
	}

	private void assertContentPathsMatch(final JsonNode result, final String... contents) throws IOException {
		final List<String> actual = new ArrayList<>();
		for (final JsonNode outputFile : result.get("outputFiles")) {
			actual.add(Files.readString(Path.of(outputFile.get("contentPath").get("absolutePath").asText())));
		}
		Assert.assertEquals(Arrays.asList(contents), actual);
	}

	private static void assertNoStackTrace(final Execution execution) {
		Assert.assertFalse(execution.stderr, execution.stderr.contains("\tat "));
	}

	// Unpackage

	@Test
	public void unpackageStaysWithinOutputPath() throws Exception {
		final Path absolute = folder.getRoot().toPath().resolve("absolute.txt");
		writeStream("a.flowfilev3", "../escaped.txt", "1", absolute.toString(), "2", "..\\windows.txt", "3", "..", "4",
				"sub/", "5");

		final Execution execution = unpackage(in, out);

		Assert.assertEquals(execution.stdout, 0, execution.exitCode);
		Assert.assertEquals(Arrays.asList("in", "out"), list(folder.getRoot().toPath()));
		Assert.assertEquals("1", Files.readString(out.resolve("escaped.txt")));
		Assert.assertEquals("2", Files.readString(out.resolve("absolute.txt")));
		Assert.assertEquals("3", Files.readString(out.resolve("windows.txt")));
		assertContentPathsMatch(json(execution), "1", "2", "3", "4", "5");
	}

	@Test
	public void unpackageKeepsAllContentWhenFilenamesCollide() throws Exception {
		writeStream("a.flowfilev3", "same.txt", "one", "same.txt", "two", "other", "three", "other", "four");

		final Execution execution = unpackage(in, out);

		Assert.assertEquals(execution.stdout, 0, execution.exitCode);
		Assert.assertEquals(Arrays.asList("other", "other_1", "same.txt", "same_1.txt"), list(out));
		assertContentPathsMatch(json(execution), "one", "two", "three", "four");
	}

	@Test
	public void unpackageDoesNotOverwriteExistingFiles() throws Exception {
		Files.writeString(out.resolve("same.txt"), "existing");
		writeStream("a.flowfilev3", "same.txt", "one");

		Assert.assertEquals(0, unpackage(in, out).exitCode);
		Assert.assertEquals("existing", Files.readString(out.resolve("same.txt")));
		Assert.assertEquals("one", Files.readString(out.resolve("same_1.txt")));
	}

	@Test
	public void unpackageContinuesWhenFileCannotBeRenamed() throws Exception {
		final String tooLong = String.join("", Collections.nCopies(1000, "a"));
		writeStream("a.flowfilev3", tooLong, "one", "b.txt", "two");

		final Execution execution = unpackage(in, out);

		Assert.assertEquals(1, execution.exitCode);
		Assert.assertEquals(1, json(execution).get("errors").size());
		assertContentPathsMatch(json(execution), "one", "two");
	}

	@Test
	public void unpackageReportsFailureInExitCode() throws Exception {
		Files.writeString(in.resolve("a.flowfilev3"), "this is not a FlowFile");
		Assert.assertEquals(1, unpackage(in, out).exitCode);

		Files.write(in.resolve("a.flowfilev3"), new byte[0]);
		Assert.assertEquals(1, unpackage(in, out).exitCode);

		Assert.assertEquals(1, unpackage(in, out.resolve("missing")).exitCode);
		Assert.assertEquals(1, unpackage(in.resolve("missing"), out).exitCode);
	}

	@Test
	public void unpackageUuidOption() throws Exception {
		writeStream("a.flowfilev3", "a.txt", "one");

		final JsonNode withUuid = json(unpackage(in, out, "--uuid"));
		Assert.assertTrue(withUuid.get("uuidFilenames").asBoolean());
		assertContentPathsMatch(withUuid, "one");
		Assert.assertFalse(Files.exists(out.resolve("a.txt")));

		final JsonNode withoutUuid = json(unpackage(in, out));
		Assert.assertFalse(withoutUuid.get("uuidFilenames").asBoolean());
		assertContentPathsMatch(withoutUuid, "one");
		Assert.assertTrue(Files.exists(out.resolve("a.txt")));
	}

	@Test
	public void unpackageRequiresOutputPath() {
		final Execution execution = execute("flowfiles", "unpackage", "--in", in);
		Assert.assertEquals(2, execution.exitCode);
		assertNoStackTrace(execution);
	}

	// Package

	@Test(timeout = 30000)
	public void packageDoesNotIncludeItsOwnOutput() throws Exception {
		Files.writeString(in.resolve("a.txt"), "hello");

		for (int index = 0; index < 2; index++) {
			final Execution execution = packageFiles(in, in);
			Assert.assertEquals(execution.stdout, 0, execution.exitCode);
			Assert.assertEquals(1, json(execution).get("outputFiles").size());
		}

		final Path file = in.resolve("a.txt");
		Assert.assertEquals(1, packageFiles(file, file).exitCode);
		Assert.assertEquals("hello", Files.readString(file));
	}

	@Test
	public void packageReportsContentPathOfEachFile() throws Exception {
		Files.writeString(in.resolve("a.txt"), "same");
		Files.writeString(in.resolve("b.txt"), "same");

		final JsonNode result = json(packageFiles(in, out));

		assertContentPathsMatch(result, "same", "same");
		final List<String> names = new ArrayList<>();
		result.get("outputFiles").forEach(x -> names.add(x.get("contentPath").get("filename").asText()));
		Collections.sort(names);
		Assert.assertEquals(Arrays.asList("a.txt", "b.txt"), names);
	}

	@Test
	public void packageKeepAttributesOption() throws Exception {
		Files.writeString(in.resolve("a.txt"), "hello");

		for (final String arg : new String[] { "--keep-attributes", "-k", "--keep-attributes=true" }) {
			final JsonNode attributes = json(packageFiles(in, out, arg)).at("/outputFiles/0/attributes");
			Assert.assertEquals(arg, "a.txt", attributes.path("filename").asText());
		}

		for (final String arg : new String[] { "--no-keep-attributes", "--keep-attributes=false" }) {
			final JsonNode attributes = json(packageFiles(in, out, arg, "-a", "name=${filename}"))
					.at("/outputFiles/0/attributes");
			Assert.assertEquals(arg, "{\"name\":\"a.txt\"}", attributes.toString());
		}
	}

	@Test
	public void packageExtensionOption() throws Exception {
		Files.writeString(in.resolve("a.txt"), "hello");

		Assert.assertEquals(0, packageFiles(in, out, "--extension", ".foo").exitCode);
		Assert.assertEquals(Collections.singletonList("data.foo"), list(out));
	}

	@Test
	public void packageAttributeExpressions() throws Exception {
		Files.writeString(in.resolve("a.txt"), "hello");

		final JsonNode attributes = json(packageFiles(in, out, "-a", "filename=${filename}.bak", "-a", "first=1", "-a",
				"second=${first}2")).at("/outputFiles/0/attributes");

		Assert.assertEquals("a.txt.bak", attributes.get("filename").asText());
		Assert.assertEquals("12", attributes.get("second").asText());
	}

	@Test
	public void packageRejectsInvalidVersion() throws Exception {
		Files.writeString(in.resolve("a.txt"), "hello");

		final Execution execution = packageFiles(in, out, "--flowfile-version", "9");

		Assert.assertEquals(1, execution.exitCode);
		assertNoStackTrace(execution);
		Assert.assertEquals("Bad FlowFile Package Version Given: 9",
				json(execution).at("/errors/0/exception").asText());
	}

	@Test
	public void packageVersion1RejectsSeveralFiles() throws Exception {
		Files.writeString(in.resolve("a.txt"), "hello");
		Files.writeString(in.resolve("b.txt"), "world");

		final Execution execution = packageFiles(in, out, "--flowfile-version", "1");

		Assert.assertEquals(1, execution.exitCode);
		Assert.assertTrue(json(execution).at("/errors/0/exception").asText().contains("version 1 can only contain one"));
		Assert.assertEquals(Collections.emptyList(), list(out));
	}

	// Jars

	private static byte[] zip(final Map<String, String> entries) throws IOException {
		final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (ZipOutputStream zos = new ZipOutputStream(bytes)) {
			for (final Map.Entry<String, String> entry : entries.entrySet()) {
				zos.putNextEntry(new ZipEntry(entry.getKey()));
				zos.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
				zos.closeEntry();
			}
		}
		return bytes.toByteArray();
	}

	@Test
	public void inspectJarDoesNotResolveExternalEntities() throws Exception {
		final Path secret = Files.writeString(in.resolve("secret.txt"), "TOP-SECRET");
		final Path nar = in.resolve("a.nar");
		final Map<String, String> entries = new HashMap<>();
		entries.put("META-INF/MANIFEST.MF", "Manifest-Version: 1.0\n\n");
		entries.put("META-INF/docs/extension-manifest.xml", "<!DOCTYPE m [<!ENTITY x SYSTEM \"" + secret.toUri()
				+ "\">]><extensionManifest><systemApiVersion>&x;</systemApiVersion><extensions/></extensionManifest>");
		Files.write(nar, zip(entries));

		final Execution execution = execute("jars", "inspect", nar);

		Assert.assertEquals(0, execution.exitCode);
		Assert.assertFalse(execution.stdout, execution.stdout.contains("TOP-SECRET"));
	}

	@Test
	public void inspectJarParsesNar() throws Exception {
		final Path nar = in.resolve("a.nar");
		Files.write(nar, zip(Collections.singletonMap("META-INF/docs/extension-manifest.xml",
				"<extensionManifest><systemApiVersion>1.23.2</systemApiVersion><extensions/></extensionManifest>")));

		final Execution execution = execute("jars", "inspect", nar);

		// This also has no META-INF/MANIFEST.MF
		Assert.assertEquals(0, execution.exitCode);
		Assert.assertEquals("1.23.2", json(execution).at("/narDetails/systemApiVersion").asText());
		Assert.assertTrue(json(execution).get("mainClass").isNull());
	}

	@Test
	public void inspectJarRequiresFile() {
		final Execution execution = execute("jars", "inspect");
		Assert.assertEquals(2, execution.exitCode);
		assertNoStackTrace(execution);
	}

	// Maven

	private void createProject(final String artifactId, final String mainClass) throws IOException {
		final Path project = Files.createDirectories(in.resolve(artifactId));
		Files.writeString(project.resolve(artifactId + "-1.0.pom"),
				"<project><modelVersion>4.0.0</modelVersion><groupId>com.example</groupId><artifactId>" + artifactId
						+ "</artifactId><version>1.0</version><name>" + artifactId + "</name><description>Test</description></project>");
		final Map<String, String> entries = new HashMap<>();
		entries.put("META-INF/MANIFEST.MF", "Manifest-Version: 1.0\n"
				+ (mainClass == null ? "" : "Main-Class: " + mainClass + "\n") + "\n");
		Files.write(project.resolve(artifactId + "-1.0.jar"), zip(entries));
	}

	@Test
	public void docsReportsManPageFailureInExitCode() throws Exception {
		createProject("a", "does.not.Exist");

		Assert.assertEquals(0, execute("maven", "docs", "--workdir", in, "a").exitCode);
		Assert.assertNotEquals(0, execute("maven", "docs", "--workdir", in, "--is-picocli", "a").exitCode);
	}

	@Test
	public void mavenCoordinateFilters() throws Exception {
		createProject("a", null);
		createProject("b", null);

		Assert.assertEquals(0, execute("maven", "docs", "--workdir", in, "-m", "com.example:b", "a", "b").exitCode);
		Assert.assertEquals(Arrays.asList("b", "index.html"), list(in.resolve("dist")));

		Assert.assertEquals(1, execute("maven", "docs", "--workdir", in, "-m", "com.example:c", "a", "b").exitCode);

		final Execution invalid = execute("maven", "docs", "--workdir", in, "-m", "invalid", "a");
		Assert.assertEquals(2, invalid.exitCode);
		assertNoStackTrace(invalid);
	}

	@Test
	public void parseCoordinate() {
		for (final String coordinate : new String[] { "com.example:a:jar:1.0", "com.example:a:jar:sources:1.0" }) {
			Assert.assertEquals(coordinate, MavenCoordinate.parseCoordinate(coordinate).getCoordinate());
		}
		Assert.assertEquals("1.0", MavenCoordinate.parseCoordinate("com.example:a:1.0").getVersion());
	}

	// Help

	@Test
	public void allCommandsHaveHelp() {
		assertHelp(new CommandLine(new App()), new ArrayList<>());
	}

	@Test
	public void optionsWithoutAnEffectAreRejected() {
		// These would otherwise be ignored without a warning
		Assert.assertEquals(2, execute("maven", "docs", "--gpg-user", "user").exitCode);
		Assert.assertEquals(2, execute("maven", "bundle", "--is-picocli").exitCode);
	}

	@Test
	public void optionsHaveDescriptionsAndConsistentNames() {
		assertOptions(new CommandLine(new App()));
	}

	private static void assertOptions(final CommandLine cmd) {
		cmd.getCommandSpec().options().forEach(option -> {
			Assert.assertTrue(option.toString(), option.description().length > 0);
			Assert.assertTrue(option.longestName(), option.longestName().matches("--[a-z]+(-[a-z]+)*"));
		});
		// Examples that are wrapped cannot be copied and pasted
		for (final String example : cmd.getCommandSpec().usageMessage().footer()) {
			Assert.assertTrue(example, example.length() < cmd.getUsageHelpWidth());
		}
		cmd.getSubcommands().forEach((name, subcommand) -> {
			Assert.assertTrue(name, name.matches("[a-z]+(-[a-z]+)*"));
			assertOptions(subcommand);
		});
	}

	private static void assertHelp(final CommandLine cmd, final List<Object> path) {
		final List<Object> args = new ArrayList<>(path);
		args.add("--help");
		final Execution execution = execute(args.toArray());
		Assert.assertEquals(args.toString(), 0, execution.exitCode);
		Assert.assertTrue(args.toString(), execution.stdout.contains("Usage: nf2t"));

		cmd.getSubcommands().forEach((name, subcommand) -> {
			final List<Object> subcommandPath = new ArrayList<>(path);
			subcommandPath.add(name);
			assertHelp(subcommand, subcommandPath);
		});
	}
}
