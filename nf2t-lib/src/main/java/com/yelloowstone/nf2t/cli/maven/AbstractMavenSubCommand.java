package com.yelloowstone.nf2t.cli.maven;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;

import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.ParameterException;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

import com.yelloowstone.nf2t.maven.MavenCoordinate;
import com.yelloowstone.nf2t.maven.MavenParser;
import com.yelloowstone.nf2t.maven.MavenProject;

public abstract class AbstractMavenSubCommand implements Callable<Integer> {

	@Option(names = { "-w",
			"--workdir" }, paramLabel = "DIR", description = "The directory that project directories are relative to. Default: the current directory.", defaultValue = ".")
	private Path workdir;

	@Option(names= {"-m", "--maven-coordinate-filters"}, paramLabel = "COORDINATE", description = "Only process projects matching this Maven coordinate, formatted as groupId:artifactId[:packaging[:classifier]][:version]. Can be given more than once. Default: all projects.", required=false)
	private String[] mavenCoordinateFilters = new String[0];
	
	@Option(names = { "-h", "--help" }, usageHelp = true, description = "Show this help message and exit.")
	private boolean helpRequested;

	@Spec
	private CommandSpec spec;

	@Parameters(paramLabel = "PROJECT_DIR", description = "The Maven projects to process, which must already be built. Default: the working directory itself.", defaultValue = ".")
	private String[] projectDirNames;

	public Path getWorkdir() {
		return workdir;
	}
	
	/**
	 * @return whether projects with a main class should be treated as Picocli applications.
	 */
	protected boolean isPicocli() {
		return false;
	}

	public String[] getMavenCoordinateFilters() {
		return mavenCoordinateFilters;
	}
	
	public String[] getProjectDirNames() {
		return projectDirNames;
	}
	
	public Path[] getInputPaths() {
		final Path[] results = new Path[this.projectDirNames.length];
		for (int index = 0; index < this.projectDirNames.length; index++) {
			results[index] = workdir.resolve(this.projectDirNames[index]);
		}

		return results;
	}

	public abstract Integer processProjects(final List<MavenProject> mavenProjects);

	@Override
	public Integer call() throws Exception {
		final MavenCoordinate[] mavenCoordinateFiltersParsed = new MavenCoordinate[mavenCoordinateFilters.length];
		for(int index = 0; index < mavenCoordinateFilters.length; index++) {
			try {
				mavenCoordinateFiltersParsed[index] = MavenCoordinate.parseCoordinate(mavenCoordinateFilters[index]);
			} catch(IllegalArgumentException e) {
				throw new ParameterException(spec.commandLine(), "Invalid Maven coordinate \"" + mavenCoordinateFilters[index] + "\": " + e.getMessage(), e);
			}
		}
		
		final MavenParser parser = new MavenParser();
		
		//TODO: Determine Maven coordinates
		final List<MavenProject> mavenProjects = parser.parseMavenProjects(isPicocli(), mavenCoordinateFiltersParsed, getInputPaths());
		if(mavenProjects == null) {
			return 1;
		}
		
		if(mavenProjects.isEmpty()) {
			System.err.println("No projects matched the given Maven coordinate(s): " + String.join(", ", mavenCoordinateFilters));
			return 1;
		}
		
		System.out.println(ConsoleColors.CYAN + "Projects: " + mavenProjects + ConsoleColors.RESET);

		return processProjects(mavenProjects);
	}
}
