package com.yelloowstone.nf2t.cli.jars;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Callable;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yelloowstone.nf2t.jars.JarDetails;
import com.yelloowstone.nf2t.maven.MavenParser;

import picocli.CommandLine.Command;
import picocli.CommandLine.IVersionProvider;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

@Command(name = "inspect", description = {
		"Print the details of JAR or NAR files as JSON, with one line for each file.",
		"This includes the manifest, the Maven coordinates, and for a NAR the extensions listed in its extension-manifest.xml." }, footerHeading = "%nExample:%n", footer = "  nf2t jars inspect my-processors.nar")
public class SubCommandInspectJar implements Callable<Integer>, IVersionProvider {

	@Option(names = { "-h", "--help" }, usageHelp = true, description = "Show this help message and exit.")
	private boolean helpRequested;

	@Parameters(arity = "1..*", paramLabel = "FILE", description = "The JAR or NAR files to inspect.")
	private Path[] narPaths;
	private final ObjectMapper mapper;
	private final MavenParser jarParser;

	@Spec
	private CommandSpec spec;

	public SubCommandInspectJar() {
		super();
		this.mapper = new ObjectMapper();
		this.jarParser = new MavenParser();
	}

	@Override
	public String[] getVersion() throws Exception {
		// This method cannot be called, it it a sub-method.
		return new String[] {};
	}

	@Override
	public Integer call() throws Exception {
		for (final Path narPath : narPaths) {
			if (!Files.isRegularFile(narPath)) {
				System.err.println("File not found: " + narPath.toAbsolutePath());
				return 1;
			}

			try (final InputStream fileInputStream = Files.newInputStream(narPath)) {				
				final JarDetails jarDetails = jarParser.parseJar(fileInputStream).build();

				final String result = this.mapper.writer().writeValueAsString(jarDetails);
				getSpec().commandLine().getOut().println(result);

			} catch (Exception e) {
				e.printStackTrace();
				return 1;
			}
		}

		return 0;
	}

	private CommandSpec getSpec() {
		return this.spec;
	}

	public ObjectMapper getMapper() {
		return this.mapper;
	}
}
