package com.yelloowstone.nf2t.mavenCentralCli;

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

public abstract class AbstractSubCommand implements Callable<Integer> {

	@Option(names = { "-w",
			"--workdir" }, description = "The Working directory, which helps to determine the default paths of other arguments.", defaultValue = ".")
	private Path workdir;

	@Option(names = { "--gpgUser", "-u" }, required = false, description = {
			"The local GPG user that will be fed into GPG command." })
	private String gpgUser;
	
	@Option(names= {"--mavenCoordinateFilters", "-m"}, description = "Only process projects matching the given Maven coordinate(s), formatted as groupId:artifactId[:packaging[:classifier]][:version].", required=false)
	private String[] mavenCoordinateFilters = new String[0];
	
	@Option(names= {"--isPicocli", "-p"}, description = "Is Picocli Project.", defaultValue="false")
	private boolean isPicocli;
	
	@Option(names = { "-h", "--help" }, usageHelp = true, description = "Show this help message and exit.")
	private boolean helpRequested;

	@Spec
	private CommandSpec spec;

	@Parameters(description = "The directories of the Maven projects to process, relative to the working directory.", defaultValue = ".")
	private String[] projectDirNames;

	public Path getWorkdir() {
		return workdir;
	}
	
	public String getGpgUser() {
		return gpgUser;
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
		final List<MavenProject> mavenProjects = parser.parseMavenProjects(isPicocli, mavenCoordinateFiltersParsed, getInputPaths());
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
