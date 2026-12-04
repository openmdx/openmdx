/*
 * ====================================================================
 * Project:     openMDX, http://www.openmdx.org/
 * Description: GenerateModelsTask
 * Owner:       the original authors.
 * ====================================================================
 *
 * This software is published under the BSD license as listed below.
 * 
 * Redistribution and use in source and binary forms, with or
 * without modification, are permitted provided that the following
 * conditions are met:
 * 
 * * Redistributions of source code must retain the above copyright
 *   notice, this list of conditions and the following disclaimer.
 * 
 * * Redistributions in binary form must reproduce the above copyright
 *   notice, this list of conditions and the following disclaimer in
 *   the documentation and/or other materials provided with the
 *   distribution.
 * 
 * * Neither the name of the openMDX team nor the names of its
 *   contributors may be used to endorse or promote products derived
 *   from this software without specific prior written permission.
 * 
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND
 * CONTRIBUTORS "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES,
 * INCLUDING, BUT NOT LIMITED TO, THE IMPLIED WARRANTIES OF
 * MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS
 * BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL,
 * EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED
 * TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE,
 * DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON
 * ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
 * OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY
 * OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 * 
 * ------------------
 * 
 * This product includes software developed by other organizations as
 * listed in the NOTICE file.
 */
package org.openmdx.gradle

import org.gradle.api.file.ArchiveOperations
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.JavaExec
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import javax.inject.Inject

abstract class GenerateModelsTask : JavaExec() {

	@get:Input
    val generateFlavour = if (project.hasProperty("flavour")) project.property("flavour") else "4"

	@get:Inject
	abstract val fileSystemOperations: FileSystemOperations

	@get:Inject
	abstract val archiveOperations: ArchiveOperations

	@get:Input
	var extractXmiResources = false

	@get:Input
	var extractOrmProperties = false

	init {
		val projectName = project.name
		val buildDirectory = project.layout.buildDirectory
		val modelZip = buildDirectory.file("generated/sources/model/openmdx-$projectName-models.zip")
		val xmiZip = buildDirectory.file("generated/sources/model/openmdx-$projectName.openmdx-xmi.zip")
		val emfZip = buildDirectory.file("generated/sources/model/openmdx-$projectName.openmdx-emf.zip")
		val emfFiles = project.fileTree("src/model/emf")
		outputs.file(emfZip)
		mainClass.set("org.openmdx.application.mof.externalizer.xmi.XMIExternalizer")
		args = listOf(
		    "--flavour=${generateFlavour}",
			"--pathMapSymbol=openMDX 2 ~ Core (EMF)",
			"--pathMapPath=file:" + File("${project.rootDir}/core/src/model/emf") + "/",
			"--pathMapSymbol=openMDX 2 ~ Security (EMF)",
			"--pathMapPath=file:" + File("${project.rootDir}/security/src/model/emf") + "/",
			"--pathMapSymbol=openMDX 2 ~ Portal (EMF)",
			"--pathMapPath=file:" + File("${project.rootDir}/portal/src/model/emf") + "/",
			"--url=file:src/model/emf/models.uml",
			"--xmi=emf",
			"--out=" + project.layout.buildDirectory.file("generated/sources/model/openmdx-${project.getName()}-models.zip").get().asFile,
			"--openmdxjdo=" + File("${project.projectDir}/src/main/resources"),
			"--markdown-annotations",
			"--format=xmi1",
			"--format=cci2",
			"--format=jmi1",
			"--format=jpa3",
			"--format=mof1",
			"--format=pimdoc:" + File("${project.projectDir}/src/model/doc"),
			"%"
		)
		doLast {
			ZipFile(modelZip.get().asFile).use { source ->
				ZipOutputStream(xmiZip.get().asFile.outputStream().buffered()).use { target ->
					val directories = mutableSetOf<String>()
					source.entries().asSequence().filter {
						!it.isDirectory && (it.name.endsWith(".xsd") || it.name.endsWith(".xml") || it.name.endsWith(".wbxml"))
					}.forEach { entry ->
						var position = entry.name.indexOf('/')
						while (position >= 0) {
							val directory = entry.name.substring(0, position + 1)
							if (directories.add(directory)) {
								target.putNextEntry(ZipEntry(directory))
								target.closeEntry()
							}
							position = entry.name.indexOf('/', position + 1)
						}
						target.putNextEntry(ZipEntry(entry.name).apply { time = entry.time })
						source.getInputStream(entry).use { it.copyTo(target) }
						target.closeEntry()
					}
				}
			}
			ZipOutputStream(emfZip.get().asFile.outputStream().buffered()).use { target ->
				emfFiles.visit {
					val entryName = relativePath.pathString + if (isDirectory) "/" else ""
					target.putNextEntry(ZipEntry(entryName).apply { time = lastModified })
					if (!isDirectory) file.inputStream().use { it.copyTo(target) }
					target.closeEntry()
				}
			}
			val models = archiveOperations.zipTree(modelZip)
			fileSystemOperations.copy {
				from(models) { include("META-INF/") }
				into(buildDirectory.dir("resources/main"))
			}
			fileSystemOperations.copy {
				from(models) { include("**/*.html", "style-sheet.css", "*.png", "*.svg") }
				into(buildDirectory.dir("pimdoc"))
			}
			fileSystemOperations.copy {
				from(models) { include("**/*.dot") }
				into(buildDirectory.dir("generated/sources/dot"))
			}
			fileSystemOperations.copy {
				from(models) { include("**/*.java") }
				into(buildDirectory.dir("generated/sources/java/main"))
			}
			if (extractXmiResources) {
				fileSystemOperations.copy {
					from(archiveOperations.zipTree(xmiZip))
					into(buildDirectory.dir("generated/resources/main"))
				}
			}
			if (extractOrmProperties) {
				fileSystemOperations.copy {
					from(models) { include("**/openmdxorm.properties") }
					into(buildDirectory.dir("generated/resources/main"))
				}
			}
		}
	}

}
