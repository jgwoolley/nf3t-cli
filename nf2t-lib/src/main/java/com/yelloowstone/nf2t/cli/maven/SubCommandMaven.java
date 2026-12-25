package com.yelloowstone.nf2t.cli.maven;

import java.util.concurrent.Callable;

import com.yelloowstone.nf2t.cli.App;

import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.ParameterException;
import picocli.CommandLine.Spec;

/**
 * @author 26191568+jgwoolley@users.noreply.github.com
 */
@Command(name = "maven", versionProvider = App.class, subcommands = { SubCommandGenerateDocs.class,
		SubCommandGenerateMavenCentralZip.class }, mixinStandardHelpOptions = true, description = "Generate documentation and Maven Central bundles for built Maven projects.")
public class SubCommandMaven implements Callable<Integer> {

	@Spec
	private CommandSpec spec;

	@Override
	public Integer call() throws Exception {
		throw new ParameterException(spec.commandLine(), "Missing required subcommand.");
	}
}
