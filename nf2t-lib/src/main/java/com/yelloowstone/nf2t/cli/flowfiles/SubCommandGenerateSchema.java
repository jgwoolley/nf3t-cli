package com.yelloowstone.nf2t.cli.flowfiles;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import com.fasterxml.jackson.module.jsonSchema.JsonSchema;
import com.fasterxml.jackson.module.jsonSchema.factories.SchemaFactoryWrapper;

import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

@Command(name = "gen-schema", description = "Print the JSON Schema of the results printed by the package and unpackage commands.")
public class SubCommandGenerateSchema extends AbstractFlowFilesSubCommand {

	@Option(names = { "-o", "--out" }, paramLabel = "PATH", description = "Also write the JSON Schema to this file, or to result.schema.json if it is a directory.") 
	private String outputOption;
	
	@Override
	public Integer call() throws Exception {
		SchemaFactoryWrapper visitor = new SchemaFactoryWrapper();
		getMapper().acceptJsonFormatVisitor(FlowFileStreamResult.class, visitor);
		JsonSchema personSchema = visitor.finalSchema();
		String result = getMapper().writer().writeValueAsString(personSchema);
		getSpec().commandLine().getOut().println(result);
		
		if(outputOption != null) {
			Path out = Paths.get(outputOption);
			if(Files.isDirectory(out)) {
				out = out.resolve("result.schema.json");
			}

			if(!Files.isDirectory(out.getParent())) {
				Files.createDirectories(out.getParent());
			}
			
			Files.write(out, result.getBytes(StandardCharsets.UTF_8));
		}
		
		return 0;
	}

}
